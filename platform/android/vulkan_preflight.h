/* Real isolated Vulkan preflight: production shaders/pipeline, RGBA8 render
 * pass, submit, bounded fence, readback. WSI is checked again by the game. */
#include <string.h>
#include "../fast3d/vulkan/retail_spv.h"
#define GB_VK_DEVICE_FUNCTIONS(X) \
 X(DestroyDevice) X(GetDeviceQueue) X(CreateBuffer) X(DestroyBuffer) X(GetBufferMemoryRequirements) \
 X(AllocateMemory) X(FreeMemory) X(BindBufferMemory) X(MapMemory) X(UnmapMemory) X(InvalidateMappedMemoryRanges) \
 X(CreateImage) X(DestroyImage) X(GetImageMemoryRequirements) X(BindImageMemory) X(CreateImageView) X(DestroyImageView) \
 X(CreateRenderPass) X(DestroyRenderPass) X(CreateFramebuffer) X(DestroyFramebuffer) \
 X(CreateShaderModule) X(DestroyShaderModule) X(CreateDescriptorSetLayout) X(DestroyDescriptorSetLayout) \
 X(CreatePipelineLayout) X(DestroyPipelineLayout) X(CreateGraphicsPipelines) X(DestroyPipeline) \
 X(CreateCommandPool) X(DestroyCommandPool) X(AllocateCommandBuffers) X(BeginCommandBuffer) X(EndCommandBuffer) \
 X(CmdBeginRenderPass) X(CmdEndRenderPass) X(CmdCopyImageToBuffer) X(CmdPipelineBarrier) \
 X(CreateFence) X(DestroyFence) X(QueueSubmit) X(WaitForFences)
static uint32_t gb_vk_memory(VkPhysicalDeviceMemoryProperties *m,uint32_t bits,VkMemoryPropertyFlags flags){
 for(uint32_t i=0;i<m->memoryTypeCount;i++)if((bits&(1u<<i))&&(m->memoryTypes[i].propertyFlags&flags)==flags)return i;
 return UINT32_MAX;
}
static int gb_vk_preflight(PFN_vkGetInstanceProcAddr get,VkInstance instance,VkPhysicalDevice physical,uint32_t family,char *result,size_t capacity){
 #define DECL(n) PFN_vk##n p##n=NULL;
 GB_VK_DEVICE_FUNCTIONS(DECL)
 #undef DECL
 PFN_vkCreateDevice create=(PFN_vkCreateDevice)get(instance,"vkCreateDevice");
 PFN_vkGetDeviceProcAddr proc=(PFN_vkGetDeviceProcAddr)get(instance,"vkGetDeviceProcAddr");
 PFN_vkGetPhysicalDeviceMemoryProperties memoryProps=(PFN_vkGetPhysicalDeviceMemoryProperties)get(instance,"vkGetPhysicalDeviceMemoryProperties");
 if(!create||!proc||!memoryProps)return 0;
 VkDevice device=VK_NULL_HANDLE;VkBuffer buffer=VK_NULL_HANDLE;VkDeviceMemory bufferMemory=VK_NULL_HANDLE,imageMemory=VK_NULL_HANDLE;
 VkImage image=VK_NULL_HANDLE;VkImageView view=VK_NULL_HANDLE;VkRenderPass pass=VK_NULL_HANDLE;VkFramebuffer frame=VK_NULL_HANDLE;
 VkShaderModule modules[2]={0};VkDescriptorSetLayout descriptors=VK_NULL_HANDLE;VkPipelineLayout layout=VK_NULL_HANDLE;VkPipeline pipeline=VK_NULL_HANDLE;
 VkCommandPool pool=VK_NULL_HANDLE;VkFence fence=VK_NULL_HANDLE;void *mapped=NULL;int success=0;VkResult rc=VK_SUCCESS;
 float priority=1;const char *extension=VK_KHR_SWAPCHAIN_EXTENSION_NAME;
 VkDeviceQueueCreateInfo q={.sType=VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO,.queueFamilyIndex=family,.queueCount=1,.pQueuePriorities=&priority};
 VkDeviceCreateInfo dc={.sType=VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO,.queueCreateInfoCount=1,.pQueueCreateInfos=&q,.enabledExtensionCount=1,.ppEnabledExtensionNames=&extension};
 #define TRY(call) do{rc=(call);if(rc!=VK_SUCCESS){snprintf(result,capacity,"Vulkan: %s (%d)",#call,rc);goto cleanup;}}while(0)
 TRY(create(physical,&dc,NULL,&device));
 #define LOAD(n) p##n=(PFN_vk##n)proc(device,"vk"#n);if(!p##n){snprintf(result,capacity,"Vulkan: falta vk%s",#n);goto cleanup;}
 GB_VK_DEVICE_FUNCTIONS(LOAD)
 #undef LOAD
 VkPhysicalDeviceMemoryProperties memory;memoryProps(physical,&memory);
 VkImageCreateInfo ic={.sType=VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO,.imageType=VK_IMAGE_TYPE_2D,.format=VK_FORMAT_R8G8B8A8_UNORM,.extent={16,16,1},.mipLevels=1,.arrayLayers=1,.samples=VK_SAMPLE_COUNT_1_BIT,.tiling=VK_IMAGE_TILING_OPTIMAL,.usage=VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT|VK_IMAGE_USAGE_TRANSFER_SRC_BIT};
 TRY(pCreateImage(device,&ic,NULL,&image));VkMemoryRequirements req;pGetImageMemoryRequirements(device,image,&req);
 uint32_t type=gb_vk_memory(&memory,req.memoryTypeBits,VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);if(type==UINT32_MAX)type=gb_vk_memory(&memory,req.memoryTypeBits,0);if(type==UINT32_MAX)goto cleanup;
 VkMemoryAllocateInfo alloc={.sType=VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO,.allocationSize=req.size,.memoryTypeIndex=type};TRY(pAllocateMemory(device,&alloc,NULL,&imageMemory));TRY(pBindImageMemory(device,image,imageMemory,0));
 VkImageViewCreateInfo vc={.sType=VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO,.image=image,.viewType=VK_IMAGE_VIEW_TYPE_2D,.format=ic.format,.subresourceRange={VK_IMAGE_ASPECT_COLOR_BIT,0,1,0,1}};TRY(pCreateImageView(device,&vc,NULL,&view));
 VkAttachmentDescription att={.format=ic.format,.samples=VK_SAMPLE_COUNT_1_BIT,.loadOp=VK_ATTACHMENT_LOAD_OP_CLEAR,.storeOp=VK_ATTACHMENT_STORE_OP_STORE,.stencilLoadOp=VK_ATTACHMENT_LOAD_OP_DONT_CARE,.stencilStoreOp=VK_ATTACHMENT_STORE_OP_DONT_CARE,.initialLayout=VK_IMAGE_LAYOUT_UNDEFINED,.finalLayout=VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL};
 VkAttachmentReference ref={0,VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL};VkSubpassDescription sub={.pipelineBindPoint=VK_PIPELINE_BIND_POINT_GRAPHICS,.colorAttachmentCount=1,.pColorAttachments=&ref};
 VkSubpassDependency dependencies[2]={
 {.srcSubpass=VK_SUBPASS_EXTERNAL,.dstSubpass=0,.srcStageMask=VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT,.dstStageMask=VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT,.dstAccessMask=VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT},
 {.srcSubpass=0,.dstSubpass=VK_SUBPASS_EXTERNAL,.srcStageMask=VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT,.dstStageMask=VK_PIPELINE_STAGE_TRANSFER_BIT,.srcAccessMask=VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT,.dstAccessMask=VK_ACCESS_TRANSFER_READ_BIT}};
 VkRenderPassCreateInfo pc={.sType=VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO,.attachmentCount=1,.pAttachments=&att,.subpassCount=1,.pSubpasses=&sub,.dependencyCount=2,.pDependencies=dependencies};TRY(pCreateRenderPass(device,&pc,NULL,&pass));
 VkFramebufferCreateInfo fc={.sType=VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO,.renderPass=pass,.attachmentCount=1,.pAttachments=&view,.width=16,.height=16,.layers=1};TRY(pCreateFramebuffer(device,&fc,NULL,&frame));
 const uint32_t *code[2]={retail_vert_spv,retail_frag_spv};size_t sizes[2]={sizeof(retail_vert_spv),sizeof(retail_frag_spv)};
 for(int i=0;i<2;i++){VkShaderModuleCreateInfo sc={.sType=VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO,.codeSize=sizes[i],.pCode=code[i]};TRY(pCreateShaderModule(device,&sc,NULL,&modules[i]));}
 VkDescriptorSetLayoutBinding bindings[2]={{0,VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER,1,VK_SHADER_STAGE_FRAGMENT_BIT,NULL},{1,VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER,1,VK_SHADER_STAGE_FRAGMENT_BIT,NULL}};
 VkDescriptorSetLayoutCreateInfo ds={.sType=VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO,.bindingCount=2,.pBindings=bindings};TRY(pCreateDescriptorSetLayout(device,&ds,NULL,&descriptors));
 VkPushConstantRange push={VK_SHADER_STAGE_VERTEX_BIT|VK_SHADER_STAGE_FRAGMENT_BIT,0,16};VkPipelineLayoutCreateInfo lc={.sType=VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO,.setLayoutCount=1,.pSetLayouts=&descriptors,.pushConstantRangeCount=1,.pPushConstantRanges=&push};TRY(pCreatePipelineLayout(device,&lc,NULL,&layout));
 VkPipelineShaderStageCreateInfo stages[2]={{.sType=VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO,.stage=VK_SHADER_STAGE_VERTEX_BIT,.module=modules[0],.pName="main"},{.sType=VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO,.stage=VK_SHADER_STAGE_FRAGMENT_BIT,.module=modules[1],.pName="main"}};
 VkVertexInputBindingDescription binding={0,160,VK_VERTEX_INPUT_RATE_VERTEX};VkVertexInputAttributeDescription attrs[11]={{0,0,VK_FORMAT_R32G32B32A32_SFLOAT,0},{1,0,VK_FORMAT_R32G32_SFLOAT,16},{2,0,VK_FORMAT_R32G32_SFLOAT,24},{3,0,VK_FORMAT_R32G32B32A32_SFLOAT,32}};
 for(int i=0;i<7;i++)attrs[i+4]=(VkVertexInputAttributeDescription){(uint32_t)i+4,0,VK_FORMAT_R32G32B32A32_SFLOAT,(uint32_t)(48+16*i)};
 VkPipelineVertexInputStateCreateInfo vi={.sType=VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO,.vertexBindingDescriptionCount=1,.pVertexBindingDescriptions=&binding,.vertexAttributeDescriptionCount=11,.pVertexAttributeDescriptions=attrs};
 VkPipelineInputAssemblyStateCreateInfo ia={.sType=VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO,.topology=VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST};VkViewport viewport={0,0,16,16,0,1};VkRect2D rect={{0,0},{16,16}};
 VkPipelineViewportStateCreateInfo vp={.sType=VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO,.viewportCount=1,.pViewports=&viewport,.scissorCount=1,.pScissors=&rect};
 VkPipelineRasterizationStateCreateInfo rs={.sType=VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO,.polygonMode=VK_POLYGON_MODE_FILL,.lineWidth=1};VkPipelineMultisampleStateCreateInfo ms={.sType=VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO,.rasterizationSamples=VK_SAMPLE_COUNT_1_BIT};
 VkPipelineColorBlendAttachmentState ba={.colorWriteMask=15};VkPipelineColorBlendStateCreateInfo bs={.sType=VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO,.attachmentCount=1,.pAttachments=&ba};
 VkGraphicsPipelineCreateInfo gc={.sType=VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO,.stageCount=2,.pStages=stages,.pVertexInputState=&vi,.pInputAssemblyState=&ia,.pViewportState=&vp,.pRasterizationState=&rs,.pMultisampleState=&ms,.pColorBlendState=&bs,.layout=layout,.renderPass=pass};TRY(pCreateGraphicsPipelines(device,VK_NULL_HANDLE,1,&gc,NULL,&pipeline));
 VkBufferCreateInfo bc={.sType=VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO,.size=1024,.usage=VK_BUFFER_USAGE_TRANSFER_DST_BIT};TRY(pCreateBuffer(device,&bc,NULL,&buffer));pGetBufferMemoryRequirements(device,buffer,&req);type=gb_vk_memory(&memory,req.memoryTypeBits,VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT);if(type==UINT32_MAX)goto cleanup;
 alloc.allocationSize=req.size;alloc.memoryTypeIndex=type;TRY(pAllocateMemory(device,&alloc,NULL,&bufferMemory));TRY(pBindBufferMemory(device,buffer,bufferMemory,0));
 VkCommandPoolCreateInfo cp={.sType=VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO,.queueFamilyIndex=family};TRY(pCreateCommandPool(device,&cp,NULL,&pool));VkCommandBuffer cmd;
 VkCommandBufferAllocateInfo ca={.sType=VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO,.commandPool=pool,.level=VK_COMMAND_BUFFER_LEVEL_PRIMARY,.commandBufferCount=1};TRY(pAllocateCommandBuffers(device,&ca,&cmd));
 VkCommandBufferBeginInfo begin={.sType=VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO,.flags=VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT};TRY(pBeginCommandBuffer(cmd,&begin));VkClearValue green={.color={{0,1,0,1}}};
 VkRenderPassBeginInfo rp={.sType=VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO,.renderPass=pass,.framebuffer=frame,.renderArea=rect,.clearValueCount=1,.pClearValues=&green};pCmdBeginRenderPass(cmd,&rp,VK_SUBPASS_CONTENTS_INLINE);pCmdEndRenderPass(cmd);
 VkBufferImageCopy copy={.imageSubresource={VK_IMAGE_ASPECT_COLOR_BIT,0,0,1},.imageExtent={16,16,1}};pCmdCopyImageToBuffer(cmd,image,VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,buffer,1,&copy);
 VkBufferMemoryBarrier barrier={.sType=VK_STRUCTURE_TYPE_BUFFER_MEMORY_BARRIER,.srcAccessMask=VK_ACCESS_TRANSFER_WRITE_BIT,.dstAccessMask=VK_ACCESS_HOST_READ_BIT,.srcQueueFamilyIndex=VK_QUEUE_FAMILY_IGNORED,.dstQueueFamilyIndex=VK_QUEUE_FAMILY_IGNORED,.buffer=buffer,.size=VK_WHOLE_SIZE};pCmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_TRANSFER_BIT,VK_PIPELINE_STAGE_HOST_BIT,0,0,NULL,1,&barrier,0,NULL);TRY(pEndCommandBuffer(cmd));
 VkFenceCreateInfo fenceInfo={.sType=VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};TRY(pCreateFence(device,&fenceInfo,NULL,&fence));VkQueue queue;pGetDeviceQueue(device,family,0,&queue);VkSubmitInfo submit={.sType=VK_STRUCTURE_TYPE_SUBMIT_INFO,.commandBufferCount=1,.pCommandBuffers=&cmd};TRY(pQueueSubmit(queue,1,&submit,fence));
 rc=pWaitForFences(device,1,&fence,VK_TRUE,UINT64_C(5000000000));
 if(rc==VK_TIMEOUT){snprintf(result,capacity,"Vulkan: tiempo agotado esperando la GPU");return -1;} // Isolated process exits; never free in-flight resources or wait forever.
 if(rc!=VK_SUCCESS){snprintf(result,capacity,"Vulkan: fence (%d)",rc);goto cleanup;}
 TRY(pMapMemory(device,bufferMemory,0,VK_WHOLE_SIZE,0,&mapped));if(!(memory.memoryTypes[type].propertyFlags&VK_MEMORY_PROPERTY_HOST_COHERENT_BIT)){VkMappedMemoryRange range={.sType=VK_STRUCTURE_TYPE_MAPPED_MEMORY_RANGE,.memory=bufferMemory,.size=VK_WHOLE_SIZE};TRY(pInvalidateMappedMemoryRanges(device,1,&range));}
 unsigned char *pixel=mapped;if(pixel[0]!=0||pixel[1]!=255||pixel[2]!=0||pixel[3]!=255){snprintf(result,capacity,"Vulkan: lectura RGBA8 incorrecta");goto cleanup;}success=1;
cleanup:
 if(mapped)pUnmapMemory(device,bufferMemory);if(fence)pDestroyFence(device,fence,NULL);if(pool)pDestroyCommandPool(device,pool,NULL);if(buffer)pDestroyBuffer(device,buffer,NULL);if(bufferMemory)pFreeMemory(device,bufferMemory,NULL);
 if(pipeline)pDestroyPipeline(device,pipeline,NULL);if(layout)pDestroyPipelineLayout(device,layout,NULL);if(descriptors)pDestroyDescriptorSetLayout(device,descriptors,NULL);for(int i=0;i<2;i++)if(modules[i])pDestroyShaderModule(device,modules[i],NULL);
 if(frame)pDestroyFramebuffer(device,frame,NULL);if(pass)pDestroyRenderPass(device,pass,NULL);if(view)pDestroyImageView(device,view,NULL);if(image)pDestroyImage(device,image,NULL);if(imageMemory)pFreeMemory(device,imageMemory,NULL);if(device&&pDestroyDevice)pDestroyDevice(device,NULL);
 #undef TRY
 return success;
}
