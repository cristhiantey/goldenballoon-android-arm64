/* Native Vulkan 1.0 retail renderer. No EGL, GLES, ANGLE or WebGPU calls.
 * One fenced frame owns its streaming vertices and descriptors; presentation
 * semaphores belong to swapchain images. Textures retire after submitted work
 * and recorded commands have completed. Optional authored meshes use GLES.
 */
#define VK_NO_PROTOTYPES
#include <vulkan/vulkan.h>
#include <SDL.h>
#include <SDL_vulkan.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stddef.h>
#include <math.h>
#ifdef __ANDROID__
#include <unistd.h>
#endif
#include "gfx_vulkan.h"
#include "gfx_cc.h"
#include "../gfx_pc.h"
#include "../android/android_bridge.h"
#include "vulkan/retail_spv.h"
extern SDL_Window *g_sdlWindow;
extern uint64_t g_surfaceFrameCounter;

#define INSTANCE_FUNCTIONS(X) \
 X(CreateInstance) X(DestroyInstance) X(EnumeratePhysicalDevices) \
 X(GetPhysicalDeviceProperties) X(GetPhysicalDeviceMemoryProperties) \
 X(GetPhysicalDeviceQueueFamilyProperties) X(GetPhysicalDeviceSurfaceSupportKHR) \
 X(GetPhysicalDeviceSurfaceCapabilitiesKHR) X(GetPhysicalDeviceSurfaceFormatsKHR) \
 X(GetPhysicalDeviceFormatProperties) X(EnumerateDeviceExtensionProperties) \
 X(CreateDevice) X(DestroySurfaceKHR) X(GetDeviceProcAddr)
#define DEVICE_FUNCTIONS(X) \
 X(DestroyDevice) X(GetDeviceQueue) X(DeviceWaitIdle) X(QueueWaitIdle) \
 X(CreateSwapchainKHR) X(DestroySwapchainKHR) X(GetSwapchainImagesKHR) \
 X(AcquireNextImageKHR) X(QueuePresentKHR) X(CreateImageView) X(DestroyImageView) \
 X(CreateImage) X(DestroyImage) X(GetImageMemoryRequirements) X(AllocateMemory) \
 X(FreeMemory) X(BindImageMemory) X(CreateBuffer) X(DestroyBuffer) \
 X(GetBufferMemoryRequirements) X(BindBufferMemory) X(MapMemory) X(UnmapMemory) X(FlushMappedMemoryRanges) \
 X(CreateRenderPass) X(DestroyRenderPass) X(CreateFramebuffer) X(DestroyFramebuffer) \
 X(CreateCommandPool) X(DestroyCommandPool) X(ResetCommandPool) X(AllocateCommandBuffers) \
 X(FreeCommandBuffers) X(BeginCommandBuffer) X(EndCommandBuffer) X(CmdBeginRenderPass) \
 X(CmdEndRenderPass) X(CmdPipelineBarrier) X(CmdCopyBufferToImage) \
 X(CreateSemaphore) X(DestroySemaphore) X(CreateFence) X(DestroyFence) X(WaitForFences) \
 X(ResetFences) X(QueueSubmit) X(CreateSampler) X(DestroySampler) \
 X(CreateDescriptorSetLayout) X(DestroyDescriptorSetLayout) X(CreateDescriptorPool) \
 X(DestroyDescriptorPool) X(ResetDescriptorPool) X(AllocateDescriptorSets) X(UpdateDescriptorSets) \
 X(CreatePipelineLayout) X(DestroyPipelineLayout) X(CreateShaderModule) X(DestroyShaderModule) \
 X(CreateGraphicsPipelines) X(DestroyPipeline) X(CreatePipelineCache) X(DestroyPipelineCache) \
 X(CmdBindPipeline) X(CmdBindDescriptorSets) X(CmdBindVertexBuffers) X(CmdPushConstants) \
 X(CmdSetViewport) X(CmdSetScissor) X(CmdDraw)
#define FUNCTIONS(X) INSTANCE_FUNCTIONS(X) DEVICE_FUNCTIONS(X)
#define DECLARE(n) static PFN_vk##n v##n;
FUNCTIONS(DECLARE)
#undef DECLARE
static PFN_vkGetInstanceProcAddr getProc;
static VkInstance instance;
static VkPhysicalDevice physical;
static VkDevice device;
static VkQueue queue;
static uint32_t queueFamily;
static VkSurfaceKHR surface;
static VkSwapchainKHR swapchain;
static VkExtent2D extent;
static VkFormat colorFormat, depthFormat;
static VkPhysicalDeviceMemoryProperties memory;
static VkCommandPool commands, uploads;
static VkCommandBuffer cmd;
static VkFence fence,uploadFence;
static VkSemaphore acquired;
static VkRenderPass renderPass;
static VkDescriptorSetLayout descriptors;
static VkDescriptorPool descriptorPool;
static VkPipelineLayout pipelineLayout;
static VkPipelineCache pipelineCache;
static VkShaderModule vertexModule, fragmentModule;
static VkPipeline pipelines[3][2][2][2];
static VkSampler samplers[2][3][3];
static VkImage *images;
static VkImageView *views;
static VkFramebuffer *frames;
static VkSemaphore *presented;
static uint32_t imageCount, imageIndex;
static bool recording, resizeNeeded, overlay;
static enum GfxRenderingStatus health=GFX_RENDERING_UNINITIALIZED;

typedef struct { VkImage image; VkDeviceMemory memory; VkImageView view; } Image;
typedef struct { VkBuffer buffer; VkDeviceMemory memory; void *mapped; bool coherent; } Buffer;
static Image depth;
static Buffer vertices;
#define VERTEX_BYTES (32u*1024u*1024u)
static size_t vertexOffset;
typedef struct Texture { Image gpu; int width,height; bool used,retired; } Texture;
#define MAX_TEXTURES 4096
static Texture textures[MAX_TEXTURES];
static Image *garbage;
static size_t garbageCount,garbageCapacity;
static uint32_t selected[2];
static unsigned selectedTile;
static unsigned filtering[2],wrapS[2],wrapT[2];
static unsigned blend,depthTest,depthWrite,depthCompare;
static int viewport[4],scissor[4];
static uint32_t frameCounter;
struct ShaderProgram { uint64_t id; uint32_t flags; struct CCFeatures features; struct ShaderProgram *next; };
static struct ShaderProgram *shaders,*shader;
typedef struct { float position[4],uv[2][2],fog[4],color[7][4]; } Vertex;

static bool check(VkResult r,const char *where){
    if(r==VK_SUCCESS)return true;
    fprintf(stderr,"[Vulkan] %s failed: %d\n",where,r);
    health=GFX_RENDERING_FATAL;setenv("GB_VULKAN_FAILED","1",1);return false;
}
#define OK(call) check((call),#call)
static bool waitFence(VkFence value){
    VkResult r=vWaitForFences(device,1,&value,VK_TRUE,UINT64_C(5000000000));
#ifdef __ANDROID__
    if(r==VK_TIMEOUT){fprintf(stderr,"[Vulkan] GPU fence timed out; restarting requires GLES\n");fflush(stderr);_exit(87);}
#endif
    return check(r,"GPU fence");
}
static uint32_t memoryType(uint32_t bits,VkMemoryPropertyFlags flags){
    for(uint32_t i=0;i<memory.memoryTypeCount;i++)
        if((bits&(1u<<i))&&(memory.memoryTypes[i].propertyFlags&flags)==flags)return i;
    return UINT32_MAX;
}
static void freeImage(Image *i){
    if(i->view)vDestroyImageView(device,i->view,NULL);
    if(i->image)vDestroyImage(device,i->image,NULL);
    if(i->memory)vFreeMemory(device,i->memory,NULL);
    memset(i,0,sizeof(*i));
}
static void freeBuffer(Buffer *b){
    if(b->mapped)vUnmapMemory(device,b->memory);
    if(b->buffer)vDestroyBuffer(device,b->buffer,NULL);
    if(b->memory)vFreeMemory(device,b->memory,NULL);
    memset(b,0,sizeof(*b));
}
static bool makeBuffer(size_t bytes,VkBufferUsageFlags usage,Buffer *out){
    VkBufferCreateInfo c={.sType=VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO,.size=bytes,.usage=usage};
    if(!OK(vCreateBuffer(device,&c,NULL,&out->buffer)))return false;
    VkMemoryRequirements r;vGetBufferMemoryRequirements(device,out->buffer,&r);
    uint32_t mt=memoryType(r.memoryTypeBits,VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT|VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
    out->coherent=mt!=UINT32_MAX;
    if(mt==UINT32_MAX)mt=memoryType(r.memoryTypeBits,VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT);
    if(mt==UINT32_MAX){health=GFX_RENDERING_FATAL;return false;}
    VkMemoryAllocateInfo a={.sType=VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO,.allocationSize=r.size,.memoryTypeIndex=mt};
    return OK(vAllocateMemory(device,&a,NULL,&out->memory))&&
           OK(vBindBufferMemory(device,out->buffer,out->memory,0))&&
           OK(vMapMemory(device,out->memory,0,VK_WHOLE_SIZE,0,&out->mapped));
}
static bool flushBuffer(Buffer *b){
    if(b->coherent)return true;
    VkMappedMemoryRange range={.sType=VK_STRUCTURE_TYPE_MAPPED_MEMORY_RANGE,.memory=b->memory,.offset=0,.size=VK_WHOLE_SIZE};
    return OK(vFlushMappedMemoryRanges(device,1,&range));
}
static bool makeView(VkImage image,VkFormat format,VkImageAspectFlags aspect,VkImageView *out){
    VkImageViewCreateInfo c={.sType=VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO,.image=image,
        .viewType=VK_IMAGE_VIEW_TYPE_2D,.format=format,.subresourceRange={aspect,0,1,0,1}};
    return OK(vCreateImageView(device,&c,NULL,out));
}
static bool makeImage(uint32_t w,uint32_t h,VkFormat format,VkImageUsageFlags usage,VkImageAspectFlags aspect,Image *out){
    VkImageCreateInfo c={.sType=VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO,.imageType=VK_IMAGE_TYPE_2D,
        .format=format,.extent={w,h,1},.mipLevels=1,.arrayLayers=1,.samples=VK_SAMPLE_COUNT_1_BIT,
        .tiling=VK_IMAGE_TILING_OPTIMAL,.usage=usage,.sharingMode=VK_SHARING_MODE_EXCLUSIVE};
    if(!OK(vCreateImage(device,&c,NULL,&out->image)))return false;
    VkMemoryRequirements r;vGetImageMemoryRequirements(device,out->image,&r);
    uint32_t mt=memoryType(r.memoryTypeBits,VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
    if(mt==UINT32_MAX){health=GFX_RENDERING_FATAL;return false;}
    VkMemoryAllocateInfo a={.sType=VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO,.allocationSize=r.size,.memoryTypeIndex=mt};
    return OK(vAllocateMemory(device,&a,NULL,&out->memory))&&OK(vBindImageMemory(device,out->image,out->memory,0))&&
           makeView(out->image,format,aspect,&out->view);
}
static void collect(void){
    for(size_t i=0;i<garbageCount;i++)freeImage(&garbage[i]);garbageCount=0;
    for(unsigned i=1;i<MAX_TEXTURES;i++)if(textures[i].retired){freeImage(&textures[i].gpu);memset(&textures[i],0,sizeof(textures[i]));}
}
static bool retireImage(Image image){
    if(!image.image)return true;
    if(garbageCount==garbageCapacity){
        size_t n=garbageCapacity?garbageCapacity*2:32;
        Image *p=realloc(garbage,n*sizeof(*p));if(!p){health=GFX_RENDERING_FATAL;return false;}
        garbage=p;garbageCapacity=n;
    }
    garbage[garbageCount++]=image;return true;
}
static void destroySwapchain(void){
    if(device)vDeviceWaitIdle(device);
    for(unsigned b=0;b<3;b++)for(unsigned t=0;t<2;t++)for(unsigned w=0;w<2;w++)for(unsigned c=0;c<2;c++){
        if(pipelines[b][t][w][c])vDestroyPipeline(device,pipelines[b][t][w][c],NULL);
        pipelines[b][t][w][c]=VK_NULL_HANDLE;
    }
    for(uint32_t i=0;i<imageCount;i++){
        if(frames&&frames[i])vDestroyFramebuffer(device,frames[i],NULL);
        if(views&&views[i])vDestroyImageView(device,views[i],NULL);
        if(presented&&presented[i])vDestroySemaphore(device,presented[i],NULL);
    }
    free(frames);free(views);free(images);free(presented);
    frames=NULL;views=NULL;images=NULL;presented=NULL;imageCount=0;
    freeImage(&depth);
    if(renderPass)vDestroyRenderPass(device,renderPass,NULL);renderPass=VK_NULL_HANDLE;
    if(swapchain)vDestroySwapchainKHR(device,swapchain,NULL);swapchain=VK_NULL_HANDLE;
}
static bool createSwapchain(void){
    VkSurfaceCapabilitiesKHR cap;
    if(!OK(vGetPhysicalDeviceSurfaceCapabilitiesKHR(physical,surface,&cap)))return false;
    int w=0,h=0;SDL_Vulkan_GetDrawableSize(g_sdlWindow,&w,&h);
    if(w<=0||h<=0||cap.currentExtent.width==0||cap.currentExtent.height==0)return false;
    destroySwapchain();
    extent=cap.currentExtent;
    if(extent.width==UINT32_MAX){
        extent.width=(uint32_t)w;extent.height=(uint32_t)h;
        if(extent.width<cap.minImageExtent.width)extent.width=cap.minImageExtent.width;
        if(extent.height<cap.minImageExtent.height)extent.height=cap.minImageExtent.height;
        if(extent.width>cap.maxImageExtent.width)extent.width=cap.maxImageExtent.width;
        if(extent.height>cap.maxImageExtent.height)extent.height=cap.maxImageExtent.height;
    }
    uint32_t count=0;
    if(!OK(vGetPhysicalDeviceSurfaceFormatsKHR(physical,surface,&count,NULL))||!count||count>256)return false;
    VkSurfaceFormatKHR formats[256];if(!OK(vGetPhysicalDeviceSurfaceFormatsKHR(physical,surface,&count,formats)))return false;
    VkSurfaceFormatKHR f=formats[0];
    if(f.format==VK_FORMAT_UNDEFINED)f.format=VK_FORMAT_B8G8R8A8_UNORM;
    for(uint32_t i=0;i<count;i++)if(formats[i].format==VK_FORMAT_R8G8B8A8_UNORM||formats[i].format==VK_FORMAT_B8G8R8A8_UNORM){f=formats[i];break;}
    if(!(cap.supportedUsageFlags&VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT)){health=GFX_RENDERING_FATAL;return false;}
    colorFormat=f.format;
    uint32_t n=cap.minImageCount+1;if(cap.maxImageCount&&n>cap.maxImageCount)n=cap.maxImageCount;
    VkCompositeAlphaFlagBitsKHR alpha=VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR;
    for(unsigned bit=0;bit<4;bit++)if(cap.supportedCompositeAlpha&(1u<<bit)){alpha=(VkCompositeAlphaFlagBitsKHR)(1u<<bit);break;}
    VkSwapchainCreateInfoKHR sc={.sType=VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR,.surface=surface,
        .minImageCount=n,.imageFormat=f.format,.imageColorSpace=f.colorSpace,.imageExtent=extent,.imageArrayLayers=1,
        .imageUsage=VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT,.imageSharingMode=VK_SHARING_MODE_EXCLUSIVE,
        .preTransform=cap.currentTransform,.compositeAlpha=alpha,.presentMode=VK_PRESENT_MODE_FIFO_KHR,.clipped=VK_TRUE};
    if(!OK(vCreateSwapchainKHR(device,&sc,NULL,&swapchain))||!OK(vGetSwapchainImagesKHR(device,swapchain,&imageCount,NULL)))return false;
    if(imageCount==0||imageCount>16){health=GFX_RENDERING_FATAL;return false;}
    images=calloc(imageCount,sizeof(*images));views=calloc(imageCount,sizeof(*views));
    frames=calloc(imageCount,sizeof(*frames));presented=calloc(imageCount,sizeof(*presented));
    if(!images||!views||!frames||!presented){health=GFX_RENDERING_FATAL;return false;}
    if(!OK(vGetSwapchainImagesKHR(device,swapchain,&imageCount,images)))return false;
    VkFormat candidates[]={VK_FORMAT_D32_SFLOAT,VK_FORMAT_D16_UNORM};depthFormat=VK_FORMAT_UNDEFINED;
    for(unsigned i=0;i<2;i++){VkFormatProperties p;vGetPhysicalDeviceFormatProperties(physical,candidates[i],&p);
        if(p.optimalTilingFeatures&VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT){depthFormat=candidates[i];break;}}
    if(depthFormat==VK_FORMAT_UNDEFINED){health=GFX_RENDERING_FATAL;return false;}
    if(!makeImage(extent.width,extent.height,depthFormat,VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT,VK_IMAGE_ASPECT_DEPTH_BIT,&depth))return false;
    VkAttachmentDescription attachments[2]={
        {.format=colorFormat,.samples=VK_SAMPLE_COUNT_1_BIT,.loadOp=VK_ATTACHMENT_LOAD_OP_CLEAR,.storeOp=VK_ATTACHMENT_STORE_OP_STORE,
         .stencilLoadOp=VK_ATTACHMENT_LOAD_OP_DONT_CARE,.stencilStoreOp=VK_ATTACHMENT_STORE_OP_DONT_CARE,
         .initialLayout=VK_IMAGE_LAYOUT_UNDEFINED,.finalLayout=VK_IMAGE_LAYOUT_PRESENT_SRC_KHR},
        {.format=depthFormat,.samples=VK_SAMPLE_COUNT_1_BIT,.loadOp=VK_ATTACHMENT_LOAD_OP_CLEAR,.storeOp=VK_ATTACHMENT_STORE_OP_DONT_CARE,
         .stencilLoadOp=VK_ATTACHMENT_LOAD_OP_DONT_CARE,.stencilStoreOp=VK_ATTACHMENT_STORE_OP_DONT_CARE,
         .initialLayout=VK_IMAGE_LAYOUT_UNDEFINED,.finalLayout=VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL}};
    VkAttachmentReference color={0,VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL},z={1,VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL};
    VkSubpassDescription sub={.pipelineBindPoint=VK_PIPELINE_BIND_POINT_GRAPHICS,.colorAttachmentCount=1,.pColorAttachments=&color,.pDepthStencilAttachment=&z};
    VkSubpassDependency dep={.srcSubpass=VK_SUBPASS_EXTERNAL,.dstSubpass=0,
        .srcStageMask=VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT|VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT,
        .dstStageMask=VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT|VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT,
        .dstAccessMask=VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT|VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT};
    VkRenderPassCreateInfo rp={.sType=VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO,.attachmentCount=2,.pAttachments=attachments,
        .subpassCount=1,.pSubpasses=&sub,.dependencyCount=1,.pDependencies=&dep};
    if(!OK(vCreateRenderPass(device,&rp,NULL,&renderPass)))return false;
    VkSemaphoreCreateInfo sem={.sType=VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO};
    for(uint32_t i=0;i<imageCount;i++){
        if(!makeView(images[i],colorFormat,VK_IMAGE_ASPECT_COLOR_BIT,&views[i]))return false;
        VkImageView a[2]={views[i],depth.view};
        VkFramebufferCreateInfo fb={.sType=VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO,.renderPass=renderPass,
            .attachmentCount=2,.pAttachments=a,.width=extent.width,.height=extent.height,.layers=1};
        if(!OK(vCreateFramebuffer(device,&fb,NULL,&frames[i]))||!OK(vCreateSemaphore(device,&sem,NULL,&presented[i])))return false;
    }
    resizeNeeded=false;
    fprintf(stderr,"[Vulkan] swapchain %ux%u images=%u (native)\n",extent.width,extent.height,imageCount);
    return true;
}
static void shutdown(void){
    if(device){
        if(!vDeviceWaitIdle){if(vDestroyDevice)vDestroyDevice(device,NULL);device=VK_NULL_HANDLE;}
    }
    if(device){
        vDeviceWaitIdle(device);destroySwapchain();collect();
        for(unsigned i=0;i<MAX_TEXTURES;i++)freeImage(&textures[i].gpu);
        freeBuffer(&vertices);
        for(unsigned f=0;f<2;f++)for(unsigned s=0;s<3;s++)for(unsigned t=0;t<3;t++)
            if(samplers[f][s][t])vDestroySampler(device,samplers[f][s][t],NULL);
        if(vertexModule)vDestroyShaderModule(device,vertexModule,NULL);
        if(fragmentModule)vDestroyShaderModule(device,fragmentModule,NULL);
        if(pipelineCache)vDestroyPipelineCache(device,pipelineCache,NULL);
        if(pipelineLayout)vDestroyPipelineLayout(device,pipelineLayout,NULL);
        if(descriptorPool)vDestroyDescriptorPool(device,descriptorPool,NULL);
        if(descriptors)vDestroyDescriptorSetLayout(device,descriptors,NULL);
        if(fence)vDestroyFence(device,fence,NULL);if(uploadFence)vDestroyFence(device,uploadFence,NULL);if(acquired)vDestroySemaphore(device,acquired,NULL);
        if(commands)vDestroyCommandPool(device,commands,NULL);if(uploads)vDestroyCommandPool(device,uploads,NULL);
        vDestroyDevice(device,NULL);
    }
    if(surface)vDestroySurfaceKHR(instance,surface,NULL);
    if(instance)vDestroyInstance(instance,NULL);
    while(shaders){struct ShaderProgram *next=shaders->next;free(shaders);shaders=next;}
    free(garbage);garbage=NULL;garbageCount=garbageCapacity=0;
    device=VK_NULL_HANDLE;instance=VK_NULL_HANDLE;surface=VK_NULL_HANDLE;
    memset(textures,0,sizeof(textures));memset(samplers,0,sizeof(samplers));
    vertexModule=fragmentModule=VK_NULL_HANDLE;pipelineCache=VK_NULL_HANDLE;pipelineLayout=VK_NULL_HANDLE;
    descriptorPool=VK_NULL_HANDLE;descriptors=VK_NULL_HANDLE;fence=uploadFence=VK_NULL_HANDLE;acquired=VK_NULL_HANDLE;
    commands=uploads=VK_NULL_HANDLE;shader=NULL;recording=false;health=GFX_RENDERING_UNINITIALIZED;
}
static bool init(void){
    getProc=(PFN_vkGetInstanceProcAddr)SDL_Vulkan_GetVkGetInstanceProcAddr();if(!getProc)return false;
    vCreateInstance=(PFN_vkCreateInstance)getProc(VK_NULL_HANDLE,"vkCreateInstance");if(!vCreateInstance)return false;
    unsigned count=0;if(!SDL_Vulkan_GetInstanceExtensions(g_sdlWindow,&count,NULL)||count>32)return false;
    const char *names[32];if(!SDL_Vulkan_GetInstanceExtensions(g_sdlWindow,&count,names))return false;
    VkApplicationInfo app={.sType=VK_STRUCTURE_TYPE_APPLICATION_INFO,.pApplicationName="Golden Balloon Android V4.0",.apiVersion=VK_API_VERSION_1_0};
    VkInstanceCreateInfo ci={.sType=VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO,.pApplicationInfo=&app,.enabledExtensionCount=count,.ppEnabledExtensionNames=names};
    if(!OK(vCreateInstance(&ci,NULL,&instance)))return false;
#define LOAD(n) v##n=(PFN_vk##n)getProc(instance,"vk"#n);if(!v##n){fprintf(stderr,"[Vulkan] missing vk%s\n",#n);return false;}
    INSTANCE_FUNCTIONS(LOAD)
#undef LOAD
    if(!SDL_Vulkan_CreateSurface(g_sdlWindow,instance,&surface))return false;
    uint32_t n=0;if(!OK(vEnumeratePhysicalDevices(instance,&n,NULL))||n==0||n>32)return false;
    VkPhysicalDevice devices[32];if(!OK(vEnumeratePhysicalDevices(instance,&n,devices)))return false;
    physical=VK_NULL_HANDLE;
    for(uint32_t i=0;i<n&&!physical;i++){
        uint32_t qn=0;vGetPhysicalDeviceQueueFamilyProperties(devices[i],&qn,NULL);if(qn>128)continue;
        VkQueueFamilyProperties q[128];vGetPhysicalDeviceQueueFamilyProperties(devices[i],&qn,q);
        uint32_t en=0;vEnumerateDeviceExtensionProperties(devices[i],NULL,&en,NULL);if(en>512)continue;
        VkExtensionProperties ext[512];if(vEnumerateDeviceExtensionProperties(devices[i],NULL,&en,ext)!=VK_SUCCESS)continue;
        bool swap=false;for(uint32_t j=0;j<en;j++)if(strcmp(ext[j].extensionName,VK_KHR_SWAPCHAIN_EXTENSION_NAME)==0)swap=true;
        if(!swap)continue;
        for(uint32_t j=0;j<qn;j++){VkBool32 present=VK_FALSE;
            vGetPhysicalDeviceSurfaceSupportKHR(devices[i],j,surface,&present);
            if(q[j].queueCount&&(q[j].queueFlags&VK_QUEUE_GRAPHICS_BIT)&&present){physical=devices[i];queueFamily=j;break;}}
    }
    if(!physical)return false;
    float priority=1;const char *extension=VK_KHR_SWAPCHAIN_EXTENSION_NAME;
    VkDeviceQueueCreateInfo qc={.sType=VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO,.queueFamilyIndex=queueFamily,.queueCount=1,.pQueuePriorities=&priority};
    VkDeviceCreateInfo dc={.sType=VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO,.queueCreateInfoCount=1,.pQueueCreateInfos=&qc,.enabledExtensionCount=1,.ppEnabledExtensionNames=&extension};
    if(!OK(vCreateDevice(physical,&dc,NULL,&device)))return false;
#define LOAD_DEVICE(n) v##n=(PFN_vk##n)vGetDeviceProcAddr(device,"vk"#n);if(!v##n){fprintf(stderr,"[Vulkan] missing device vk%s\n",#n);return false;}
    DEVICE_FUNCTIONS(LOAD_DEVICE)
#undef LOAD_DEVICE
    vGetDeviceQueue(device,queueFamily,0,&queue);vGetPhysicalDeviceMemoryProperties(physical,&memory);
    VkPhysicalDeviceProperties props;vGetPhysicalDeviceProperties(physical,&props);
    fprintf(stderr,"[Vulkan] native device: %s API=%u.%u\n",props.deviceName,VK_VERSION_MAJOR(props.apiVersion),VK_VERSION_MINOR(props.apiVersion));
    VkCommandPoolCreateInfo cp={.sType=VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO,.queueFamilyIndex=queueFamily,.flags=VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT};
    if(!OK(vCreateCommandPool(device,&cp,NULL,&commands))||!OK(vCreateCommandPool(device,&cp,NULL,&uploads)))return false;
    VkCommandBufferAllocateInfo cb={.sType=VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO,.commandPool=commands,.level=VK_COMMAND_BUFFER_LEVEL_PRIMARY,.commandBufferCount=1};
    if(!OK(vAllocateCommandBuffers(device,&cb,&cmd)))return false;
    VkSemaphoreCreateInfo sem={.sType=VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO};
    VkFenceCreateInfo fc={.sType=VK_STRUCTURE_TYPE_FENCE_CREATE_INFO,.flags=VK_FENCE_CREATE_SIGNALED_BIT};
    if(!OK(vCreateSemaphore(device,&sem,NULL,&acquired))||!OK(vCreateFence(device,&fc,NULL,&fence)))return false;
    fc.flags=0;if(!OK(vCreateFence(device,&fc,NULL,&uploadFence)))return false;
    VkDescriptorSetLayoutBinding bindings[2]={
        {0,VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER,1,VK_SHADER_STAGE_FRAGMENT_BIT,NULL},
        {1,VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER,1,VK_SHADER_STAGE_FRAGMENT_BIT,NULL}};
    VkDescriptorSetLayoutCreateInfo dl={.sType=VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO,.bindingCount=2,.pBindings=bindings};
    if(!OK(vCreateDescriptorSetLayout(device,&dl,NULL,&descriptors)))return false;
    VkDescriptorPoolSize ps={VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER,32768};
    VkDescriptorPoolCreateInfo dp={.sType=VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO,.maxSets=16384,.poolSizeCount=1,.pPoolSizes=&ps};
    if(!OK(vCreateDescriptorPool(device,&dp,NULL,&descriptorPool)))return false;
    VkPushConstantRange push={VK_SHADER_STAGE_VERTEX_BIT|VK_SHADER_STAGE_FRAGMENT_BIT,0,16};
    VkPipelineLayoutCreateInfo pl={.sType=VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO,.setLayoutCount=1,.pSetLayouts=&descriptors,.pushConstantRangeCount=1,.pPushConstantRanges=&push};
    if(!OK(vCreatePipelineLayout(device,&pl,NULL,&pipelineLayout)))return false;
    VkShaderModuleCreateInfo sm={.sType=VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO,.codeSize=sizeof(retail_vert_spv),.pCode=retail_vert_spv};
    if(!OK(vCreateShaderModule(device,&sm,NULL,&vertexModule)))return false;
    sm.codeSize=sizeof(retail_frag_spv);sm.pCode=retail_frag_spv;
    if(!OK(vCreateShaderModule(device,&sm,NULL,&fragmentModule)))return false;
    VkPipelineCacheCreateInfo pc={.sType=VK_STRUCTURE_TYPE_PIPELINE_CACHE_CREATE_INFO};
    if(!OK(vCreatePipelineCache(device,&pc,NULL,&pipelineCache))||!makeBuffer(VERTEX_BYTES,VK_BUFFER_USAGE_VERTEX_BUFFER_BIT,&vertices))return false;
    if(!createSwapchain())return false;
    health=GFX_RENDERING_READY;return true;
}
static uint32_t newTexture(void){
    for(unsigned i=1;i<MAX_TEXTURES;i++)if(!textures[i].used&&!textures[i].retired){textures[i].used=true;return i;}
    health=GFX_RENDERING_FATAL;fprintf(stderr,"[Vulkan] texture capacity exceeded\n");return 0;
}
static void deleteTexture(uint32_t id){if(id&&id<MAX_TEXTURES){textures[id].used=false;textures[id].retired=true;}}
static void selectTexture(int tile,uint32_t id){if(tile>=0&&tile<2&&id<MAX_TEXTURES){selected[tile]=id;selectedTile=(unsigned)tile;}}
static bool uploadTexture(const uint8_t *rgba,int w,int h){
    uint32_t id=selected[selectedTile];Texture *t=&textures[id];
    if(!rgba||w<=0||h<=0||w>8192||h>8192)return false;
    Image fresh={0};Buffer staging={0};VkCommandBuffer upload=VK_NULL_HANDLE;bool result=false;
    if(!makeImage((uint32_t)w,(uint32_t)h,VK_FORMAT_R8G8B8A8_UNORM,VK_IMAGE_USAGE_TRANSFER_DST_BIT|VK_IMAGE_USAGE_SAMPLED_BIT,VK_IMAGE_ASPECT_COLOR_BIT,&fresh))goto done;
    if(!makeBuffer((size_t)w*h*4,VK_BUFFER_USAGE_TRANSFER_SRC_BIT,&staging))goto done;
    memcpy(staging.mapped,rgba,(size_t)w*h*4);if(!flushBuffer(&staging))goto done;
    VkCommandBufferAllocateInfo a={.sType=VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO,.commandPool=uploads,.level=VK_COMMAND_BUFFER_LEVEL_PRIMARY,.commandBufferCount=1};
    if(!OK(vAllocateCommandBuffers(device,&a,&upload)))goto done;
    VkCommandBufferBeginInfo begin={.sType=VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO,.flags=VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT};
    if(!OK(vBeginCommandBuffer(upload,&begin)))goto done;
    VkImageMemoryBarrier b={.sType=VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER,.dstAccessMask=VK_ACCESS_TRANSFER_WRITE_BIT,
        .oldLayout=VK_IMAGE_LAYOUT_UNDEFINED,.newLayout=VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
        .srcQueueFamilyIndex=VK_QUEUE_FAMILY_IGNORED,.dstQueueFamilyIndex=VK_QUEUE_FAMILY_IGNORED,.image=fresh.image,
        .subresourceRange={VK_IMAGE_ASPECT_COLOR_BIT,0,1,0,1}};
    vCmdPipelineBarrier(upload,VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT,VK_PIPELINE_STAGE_TRANSFER_BIT,0,0,NULL,0,NULL,1,&b);
    VkBufferImageCopy copy={.imageSubresource={VK_IMAGE_ASPECT_COLOR_BIT,0,0,1},.imageExtent={(uint32_t)w,(uint32_t)h,1}};
    vCmdCopyBufferToImage(upload,staging.buffer,fresh.image,VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,1,&copy);
    b.srcAccessMask=VK_ACCESS_TRANSFER_WRITE_BIT;b.dstAccessMask=VK_ACCESS_SHADER_READ_BIT;
    b.oldLayout=VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;b.newLayout=VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
    vCmdPipelineBarrier(upload,VK_PIPELINE_STAGE_TRANSFER_BIT,VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT,0,0,NULL,0,NULL,1,&b);
    if(!OK(vEndCommandBuffer(upload)))goto done;
    VkSubmitInfo submit={.sType=VK_STRUCTURE_TYPE_SUBMIT_INFO,.commandBufferCount=1,.pCommandBuffers=&upload};
    if(!OK(vResetFences(device,1,&uploadFence))||!OK(vQueueSubmit(queue,1,&submit,uploadFence))||!waitFence(uploadFence))goto done;
    if(!retireImage(t->gpu))goto done;
    t->gpu=fresh;memset(&fresh,0,sizeof(fresh));t->width=w;t->height=h;result=true;
done:
    if(upload)vFreeCommandBuffers(device,uploads,1,&upload);
    freeBuffer(&staging);freeImage(&fresh);return result;
}
static void samplerParameters(int tile,bool linear,uint32_t s,uint32_t t){
    if(tile<0||tile>1)return;filtering[tile]=linear?1:0;
    wrapS[tile]=(s&2u)?2:(s&1u)?1:0;wrapT[tile]=(t&2u)?2:(t&1u)?1:0;
}
static VkSampler sampler(unsigned tile){
    VkSampler *value=&samplers[filtering[tile]][wrapS[tile]][wrapT[tile]];if(*value)return *value;
    const VkSamplerAddressMode wrap[]={VK_SAMPLER_ADDRESS_MODE_REPEAT,VK_SAMPLER_ADDRESS_MODE_MIRRORED_REPEAT,VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE};
    VkSamplerCreateInfo s={.sType=VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO,
        .magFilter=filtering[tile]?VK_FILTER_LINEAR:VK_FILTER_NEAREST,.minFilter=filtering[tile]?VK_FILTER_LINEAR:VK_FILTER_NEAREST,
        .mipmapMode=VK_SAMPLER_MIPMAP_MODE_NEAREST,.addressModeU=wrap[wrapS[tile]],.addressModeV=wrap[wrapT[tile]],
        .addressModeW=VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE,.maxLod=0};
    if(!OK(vCreateSampler(device,&s,NULL,value)))return VK_NULL_HANDLE;return *value;
}
static VkPipeline pipeline(void){
    VkPipeline *p=&pipelines[blend][depthTest][depthWrite][depthCompare];if(*p)return *p;
    VkPipelineShaderStageCreateInfo stages[2]={
        {.sType=VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO,.stage=VK_SHADER_STAGE_VERTEX_BIT,.module=vertexModule,.pName="main"},
        {.sType=VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO,.stage=VK_SHADER_STAGE_FRAGMENT_BIT,.module=fragmentModule,.pName="main"}};
    VkVertexInputBindingDescription binding={0,sizeof(Vertex),VK_VERTEX_INPUT_RATE_VERTEX};
    VkVertexInputAttributeDescription attributes[11]={
        {0,0,VK_FORMAT_R32G32B32A32_SFLOAT,offsetof(Vertex,position)},
        {1,0,VK_FORMAT_R32G32_SFLOAT,offsetof(Vertex,uv[0])},
        {2,0,VK_FORMAT_R32G32_SFLOAT,offsetof(Vertex,uv[1])},
        {3,0,VK_FORMAT_R32G32B32A32_SFLOAT,offsetof(Vertex,fog)}};
    for(unsigned i=0;i<7;i++)attributes[4+i]=(VkVertexInputAttributeDescription){4+i,0,VK_FORMAT_R32G32B32A32_SFLOAT,(uint32_t)(offsetof(Vertex,color)+i*16)};
    VkPipelineVertexInputStateCreateInfo vi={.sType=VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO,
        .vertexBindingDescriptionCount=1,.pVertexBindingDescriptions=&binding,.vertexAttributeDescriptionCount=11,.pVertexAttributeDescriptions=attributes};
    VkPipelineInputAssemblyStateCreateInfo ia={.sType=VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO,.topology=VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST};
    VkPipelineViewportStateCreateInfo vp={.sType=VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO,.viewportCount=1,.scissorCount=1};
    VkPipelineRasterizationStateCreateInfo rs={.sType=VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO,.polygonMode=VK_POLYGON_MODE_FILL,.cullMode=VK_CULL_MODE_NONE,.frontFace=VK_FRONT_FACE_COUNTER_CLOCKWISE,.lineWidth=1};
    VkPipelineMultisampleStateCreateInfo ms={.sType=VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO,.rasterizationSamples=VK_SAMPLE_COUNT_1_BIT};
    VkPipelineDepthStencilStateCreateInfo ds={.sType=VK_STRUCTURE_TYPE_PIPELINE_DEPTH_STENCIL_STATE_CREATE_INFO,
        .depthTestEnable=depthTest,.depthWriteEnable=depthWrite,.depthCompareOp=depthCompare?VK_COMPARE_OP_LESS_OR_EQUAL:VK_COMPARE_OP_ALWAYS,.minDepthBounds=0,.maxDepthBounds=1};
    VkPipelineColorBlendAttachmentState ba={.blendEnable=blend!=0,.colorWriteMask=15,
        .srcColorBlendFactor=blend==2?VK_BLEND_FACTOR_DST_COLOR:VK_BLEND_FACTOR_SRC_ALPHA,
        .dstColorBlendFactor=blend==2?VK_BLEND_FACTOR_ZERO:VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA,
        .colorBlendOp=VK_BLEND_OP_ADD,.srcAlphaBlendFactor=VK_BLEND_FACTOR_ONE,
        .dstAlphaBlendFactor=blend==2?VK_BLEND_FACTOR_ZERO:VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA,.alphaBlendOp=VK_BLEND_OP_ADD};
    VkPipelineColorBlendStateCreateInfo bs={.sType=VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO,.attachmentCount=1,.pAttachments=&ba};
    VkDynamicState dynamic[]={VK_DYNAMIC_STATE_VIEWPORT,VK_DYNAMIC_STATE_SCISSOR};
    VkPipelineDynamicStateCreateInfo dy={.sType=VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO,.dynamicStateCount=2,.pDynamicStates=dynamic};
    VkGraphicsPipelineCreateInfo c={.sType=VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO,.stageCount=2,.pStages=stages,
        .pVertexInputState=&vi,.pInputAssemblyState=&ia,.pViewportState=&vp,.pRasterizationState=&rs,.pMultisampleState=&ms,
        .pDepthStencilState=&ds,.pColorBlendState=&bs,.pDynamicState=&dy,.layout=pipelineLayout,.renderPass=renderPass};
    if(!OK(vCreateGraphicsPipelines(device,pipelineCache,1,&c,NULL,p)))return VK_NULL_HANDLE;return *p;
}
static bool z01(void){return false;}
static void unloadShader(struct ShaderProgram *p){(void)p;shader=NULL;}
static void loadShader(struct ShaderProgram *p){shader=p;}
static struct ShaderProgram *lookupShader(uint64_t id,uint32_t flags){
    for(struct ShaderProgram *p=shaders;p;p=p->next)if(p->id==id&&p->flags==flags)return p;return NULL;
}
static struct ShaderProgram *createShader(uint64_t id,uint32_t flags){
    struct ShaderProgram *p=calloc(1,sizeof(*p));if(!p){health=GFX_RENDERING_FATAL;return NULL;}
    p->id=id;p->flags=flags;gfx_cc_get_features(id,flags,&p->features);p->next=shaders;shaders=p;shader=p;return p;
}
static void shaderInfo(struct ShaderProgram *p,uint8_t *count,bool used[2]){
    *count=(uint8_t)p->features.num_inputs;memcpy(used,p->features.used_textures,2*sizeof(bool));
}
static void setDepth(bool test,bool write,bool compare,bool primitive,uint16_t zmode){
    (void)primitive;(void)zmode;depthTest=test;depthWrite=write;depthCompare=compare;
}
static void setViewport(int x,int y,int w,int h){viewport[0]=x;viewport[1]=y;viewport[2]=w;viewport[3]=h;}
static void setScissor(int x,int y,int w,int h){scissor[0]=x;scissor[1]=y;scissor[2]=w;scissor[3]=h;}
static void setBlend(enum GfxBlendMode mode){blend=mode==GFX_BLEND_DISABLED?0:mode==GFX_BLEND_MODULATE?2:1;}
static void resize(void){resizeNeeded=true;}
static bool startFrame(void){
    if(health==GFX_RENDERING_FATAL||!device||recording)return false;
    if(!waitFence(fence))return false;
    collect();
    if(resizeNeeded&&!createSwapchain())return false;
    VkResult r=vAcquireNextImageKHR(device,swapchain,UINT64_C(1000000000),acquired,VK_NULL_HANDLE,&imageIndex);
    if(r==VK_ERROR_OUT_OF_DATE_KHR){resizeNeeded=true;return false;}
    if(r==VK_TIMEOUT||r==VK_NOT_READY)return false;
    if(r==VK_SUBOPTIMAL_KHR)resizeNeeded=true;else if(!check(r,"acquire"))return false;
    if(!OK(vResetCommandPool(device,commands,0))||!OK(vResetDescriptorPool(device,descriptorPool,0)))return false;
    vertexOffset=0;overlay=false;
    VkCommandBufferBeginInfo b={.sType=VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO,.flags=VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT};
    if(!OK(vBeginCommandBuffer(cmd,&b)))return false;
    VkClearValue clear[2]={{{{0,0,0,1}}},{.depthStencil={1,0}}};
    VkRenderPassBeginInfo begin={.sType=VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO,.renderPass=renderPass,
        .framebuffer=frames[imageIndex],.renderArea={{0,0},extent},.clearValueCount=2,.pClearValues=clear};
    vCmdBeginRenderPass(cmd,&begin,VK_SUBPASS_CONTENTS_INLINE);
    viewport[0]=viewport[1]=scissor[0]=scissor[1]=0;
    viewport[2]=scissor[2]=(int)gfx_current_dimensions.width;viewport[3]=scissor[3]=(int)gfx_current_dimensions.height;
    recording=true;return true;
}
static bool beginOverlay(void){overlay=true;return recording;}
static void draw(float *buffer,size_t floats,size_t triangles){
    if(!recording||!shader||!triangles)return;
    size_t count=triangles*3;if(count>floats/4||count>VERTEX_BYTES/sizeof(Vertex)) {health=GFX_RENDERING_FATAL;return;}
    size_t bytes=count*sizeof(Vertex);if(vertexOffset+bytes>VERTEX_BYTES){health=GFX_RENDERING_FATAL;return;}
    const struct CCFeatures *f=&shader->features;
    size_t stride=4+(f->opt_world_pos?3:0)+(f->opt_dfdx_light?6:0)+(f->used_textures[0]?2:0)+(f->used_textures[1]?2:0)+(f->opt_fog?4:0)+(size_t)f->num_inputs*(f->opt_alpha?4:3);
    if(stride*count!=floats){fprintf(stderr,"[Vulkan] rejected VBO layout: %zu != %zu\n",stride*count,floats);health=GFX_RENDERING_FATAL;return;}
    Vertex *out=(Vertex *)((char *)vertices.mapped+vertexOffset);
    for(size_t i=0;i<count;i++){
        const float *v=buffer+i*stride;memset(&out[i],0,sizeof(Vertex));memcpy(out[i].position,v,16);v+=4;
        v+=(f->opt_world_pos?3:0)+(f->opt_dfdx_light?6:0);
        for(unsigned t=0;t<2;t++)if(f->used_textures[t]){memcpy(out[i].uv[t],v,8);v+=2;}
        if(f->opt_fog){memcpy(out[i].fog,v,16);v+=4;}
        for(int c=0;c<f->num_inputs;c++){unsigned n=f->opt_alpha?4:3;memcpy(out[i].color[c],v,n*4);if(n==3)out[i].color[c][3]=1;v+=n;}
    }
    VkPipeline p=pipeline();if(!p)return;
    VkDescriptorSet set;
    VkDescriptorSetAllocateInfo a={.sType=VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO,.descriptorPool=descriptorPool,.descriptorSetCount=1,.pSetLayouts=&descriptors};
    if(!OK(vAllocateDescriptorSets(device,&a,&set)))return;
    VkDescriptorImageInfo info[2];VkWriteDescriptorSet writes[2];
    for(unsigned t=0;t<2;t++){
        Texture *texture=&textures[selected[t]];if(!texture->gpu.view)texture=&textures[0];
        info[t]=(VkDescriptorImageInfo){sampler(t),texture->gpu.view,VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL};
        writes[t]=(VkWriteDescriptorSet){.sType=VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET,.dstSet=set,.dstBinding=t,
            .descriptorCount=1,.descriptorType=VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER,.pImageInfo=&info[t]};
    }
    if(!info[0].sampler||!info[1].sampler||!info[0].imageView||!info[1].imageView){health=GFX_RENDERING_FATAL;return;}
    vUpdateDescriptorSets(device,2,writes,0,NULL);
    float rw=overlay?(float)gfx_output_dimensions.width:(float)gfx_current_dimensions.width;
    float rh=overlay?(float)gfx_output_dimensions.height:(float)gfx_current_dimensions.height;
    if(rw<=0||rh<=0)return;
    float sx=extent.width/rw,sy=extent.height/rh;
    VkViewport vp={(float)viewport[0]*sx,(rh-viewport[1]-viewport[3])*sy,(float)viewport[2]*sx,(float)viewport[3]*sy,0,1};
    int x=(int)floorf(scissor[0]*sx),y=(int)floorf((rh-scissor[1]-scissor[3])*sy);
    int right=(int)ceilf((scissor[0]+scissor[2])*sx),bottom=(int)ceilf((rh-scissor[1])*sy);
    if(x<0)x=0;if(y<0)y=0;if(right>(int)extent.width)right=(int)extent.width;if(bottom>(int)extent.height)bottom=(int)extent.height;
    if(right<=x||bottom<=y||vp.width<=0||vp.height<=0)return;
    VkRect2D clip={{x,y},{(uint32_t)(right-x),(uint32_t)(bottom-y)}};
    vCmdSetViewport(cmd,0,1,&vp);vCmdSetScissor(cmd,0,1,&clip);
    vCmdBindPipeline(cmd,VK_PIPELINE_BIND_POINT_GRAPHICS,p);
    vCmdBindDescriptorSets(cmd,VK_PIPELINE_BIND_POINT_GRAPHICS,pipelineLayout,0,1,&set,0,NULL);
    VkDeviceSize offset=vertexOffset;vCmdBindVertexBuffers(cmd,0,1,&vertices.buffer,&offset);
    uint32_t push[4]={(uint32_t)shader->id,(uint32_t)(shader->id>>32),shader->flags,frameCounter};
    vCmdPushConstants(cmd,pipelineLayout,VK_SHADER_STAGE_VERTEX_BIT|VK_SHADER_STAGE_FRAGMENT_BIT,0,16,push);
    vCmdDraw(cmd,(uint32_t)count,1,0,0);vertexOffset+=bytes;
}
static void endFrame(void){
    if(!recording)return;recording=false;
    vCmdEndRenderPass(cmd);if(!OK(vEndCommandBuffer(cmd)))return;
    if(!flushBuffer(&vertices)||!OK(vResetFences(device,1,&fence)))return;
    VkPipelineStageFlags stage=VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
    VkSubmitInfo submit={.sType=VK_STRUCTURE_TYPE_SUBMIT_INFO,.waitSemaphoreCount=1,.pWaitSemaphores=&acquired,.pWaitDstStageMask=&stage,
        .commandBufferCount=1,.pCommandBuffers=&cmd,.signalSemaphoreCount=1,.pSignalSemaphores=&presented[imageIndex]};
    if(!OK(vQueueSubmit(queue,1,&submit,fence)))return;
    VkPresentInfoKHR present={.sType=VK_STRUCTURE_TYPE_PRESENT_INFO_KHR,.waitSemaphoreCount=1,.pWaitSemaphores=&presented[imageIndex],
        .swapchainCount=1,.pSwapchains=&swapchain,.pImageIndices=&imageIndex};
    VkResult r=vQueuePresentKHR(queue,&present);
    if(r==VK_ERROR_OUT_OF_DATE_KHR||r==VK_SUBOPTIMAL_KHR)resizeNeeded=true;
    else if(!check(r,"present"))return;
    if(r==VK_SUCCESS||r==VK_SUBOPTIMAL_KHR){frameCounter++;g_surfaceFrameCounter++;
#ifdef __ANDROID__
        mdkr_android_presented();
#endif
    }
}
static void finish(void){}
static bool readFramebuffer(int x,int y,int w,int h,uint8_t *out){(void)x;(void)y;(void)w;(void)h;(void)out;return false;}
static enum GfxRenderingStatus status(void){if(health==GFX_RENDERING_FATAL)setenv("GB_VULKAN_FAILED","1",1);return health;}
static bool initWithWhite(void){
    if(!init())return false;
    static const uint8_t white[4]={255,255,255,255};selected[0]=0;
    return uploadTexture(white,1,1);
}
struct GfxRenderingAPI gfx_vulkan_api={
    .z_is_from_0_to_1=z01,.unload_shader=unloadShader,.load_shader=loadShader,
    .create_and_load_new_shader=createShader,.lookup_shader=lookupShader,.shader_get_info=shaderInfo,
    .new_texture=newTexture,.delete_texture=deleteTexture,.select_texture=selectTexture,.upload_texture=uploadTexture,
    .set_sampler_parameters=samplerParameters,.set_depth_mode=setDepth,.set_viewport=setViewport,.set_scissor=setScissor,
    .set_blend_mode=setBlend,.draw_triangles=draw,.read_framebuffer_rgb=readFramebuffer,
    .init=initWithWhite,.on_resize=resize,.start_frame=startFrame,.begin_output_overlay=beginOverlay,
    .end_frame=endFrame,.finish_render=finish,.shutdown=shutdown,.get_status=status
};
