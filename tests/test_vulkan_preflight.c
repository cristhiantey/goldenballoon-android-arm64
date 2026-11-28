/* ROM-free isolated GPU preflight using the same production SPIR-V as Android. */
#define VK_NO_PROTOTYPES
#include <vulkan/vulkan.h>
#include <dlfcn.h>
#include <assert.h>
#include <stdio.h>
#include "../platform/android/vulkan_preflight.h"
int main(void){
 void *lib=dlopen("libvulkan.so.1",RTLD_NOW);assert(lib);
 PFN_vkGetInstanceProcAddr get=(PFN_vkGetInstanceProcAddr)dlsym(lib,"vkGetInstanceProcAddr");assert(get);
 PFN_vkCreateInstance create=(PFN_vkCreateInstance)get(NULL,"vkCreateInstance");
 VkApplicationInfo app={.sType=VK_STRUCTURE_TYPE_APPLICATION_INFO,.apiVersion=VK_API_VERSION_1_0};const char *surfaceExtension=VK_KHR_SURFACE_EXTENSION_NAME;VkInstanceCreateInfo ci={.sType=VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO,.pApplicationInfo=&app,.enabledExtensionCount=1,.ppEnabledExtensionNames=&surfaceExtension};VkInstance instance;assert(create(&ci,NULL,&instance)==VK_SUCCESS);
 PFN_vkEnumeratePhysicalDevices enumerate=(PFN_vkEnumeratePhysicalDevices)get(instance,"vkEnumeratePhysicalDevices");PFN_vkGetPhysicalDeviceQueueFamilyProperties queues=(PFN_vkGetPhysicalDeviceQueueFamilyProperties)get(instance,"vkGetPhysicalDeviceQueueFamilyProperties");
 uint32_t count=4;VkPhysicalDevice devices[4];assert(enumerate(instance,&count,devices)==VK_SUCCESS);assert(count>0);
 uint32_t qn=32;VkQueueFamilyProperties q[32];queues(devices[0],&qn,q);unsigned family=0;while(family<qn&&!(q[family].queueFlags&VK_QUEUE_GRAPHICS_BIT))family++;assert(family<qn);
 char result[1024]="not tested";int okay=gb_vk_preflight(get,instance,devices[0],family,result,sizeof(result));if(!okay)fprintf(stderr,"%s\n",result);assert(okay==1);
 ((PFN_vkDestroyInstance)get(instance,"vkDestroyInstance"))(instance,NULL);dlclose(lib);puts("PASS: production Vulkan shaders/pipeline, real RGBA8 renderpass, submitted GPU commands and pixel readback");return 0;
}
