// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.

// What Vectorius needs of NVIDIA's DLSS, as plain functions Java can call: NVIDIA gives its interface only as a
// static library. Nothing here knows about the game. See build.bat.

#include <vulkan/vulkan.h>
#include <nvsdk_ngx_vk.h>
#include <nvsdk_ngx_helpers_vk.h>
#include <nvsdk_ngx_helpers_dlssg_vk.h>

#include <cfloat>
#include <cstdint>
#include <cstring>

#define EXPORT extern "C" __declspec(dllexport)

namespace {
    const char* const PROJECT = "7a5b7c0e-3f0d-4d0b-9f39-5a1c5e6d7b21";
    const char* const ENGINE_VERSION = "1.0";
    // What the system can do, and the parameters of the upscaler. The pictures between frames have their own.
    NVSDK_NGX_Parameter* capabilities = nullptr;

    struct Common {
        const wchar_t* paths[1];
        NVSDK_NGX_FeatureCommonInfo info = {};

        explicit Common(const wchar_t* directory) : paths{directory} {
            info.PathListInfo.Path = paths;
            info.PathListInfo.Length = 1;
            info.LoggingInfo.MinimumLoggingLevel = NVSDK_NGX_LOGGING_LEVEL_OFF;
        }
    };

    NVSDK_NGX_FeatureDiscoveryInfo discovery(NVSDK_NGX_Feature feature, const wchar_t* directory, const Common& common) {
        NVSDK_NGX_FeatureDiscoveryInfo result = {};
        result.SDKVersion = NVSDK_NGX_Version_API;
        result.FeatureID = feature;
        result.Identifier.IdentifierType = NVSDK_NGX_Application_Identifier_Type_Project_Id;
        result.Identifier.v.ProjectDesc.ProjectId = PROJECT;
        result.Identifier.v.ProjectDesc.EngineType = NVSDK_NGX_ENGINE_TYPE_CUSTOM;
        result.Identifier.v.ProjectDesc.EngineVersion = ENGINE_VERSION;
        result.ApplicationDataPath = directory;
        result.FeatureInfo = &common.info;
        return result;
    }
}

// Has the layout of the Java side.
struct Image {
    uint64_t view;
    uint64_t image;
    int32_t format;
    uint32_t aspect;
    uint32_t width;
    uint32_t height;
};

struct Frame {
    Image color;
    Image depth;
    Image velocity;
    Image reactive;
    Image output;
    float jitterX;
    float jitterY;
    float velocityScaleX;
    float velocityScaleY;
    float milliseconds;
    int32_t reset;
};
static_assert(sizeof(Image) == 32 && sizeof(Frame) == 184, "the Java side counts on this");

static NVSDK_NGX_Resource_VK resource(const Image& image, bool written) {
    VkImageSubresourceRange range = {image.aspect, 0, 1, 0, 1};
    return NVSDK_NGX_Create_ImageView_Resource_VK((VkImageView) image.view, (VkImage) image.image, range, (VkFormat) image.format, image.width, image.height, written);
}

// All of them return 1 when everything went well, like the library.

// Whether the card, its driver and the system can do it, before there is a device. 0 if so, or else the reasons NVIDIA lists.
EXPORT int32_t vectorius_dlss_supported(VkInstance instance, VkPhysicalDevice card, const wchar_t* directory, intptr_t frames, uint32_t* reasons) {
    Common common(directory);
    NVSDK_NGX_FeatureDiscoveryInfo info = discovery(frames ? NVSDK_NGX_Feature_FrameGeneration : NVSDK_NGX_Feature_SuperSampling, directory, common);
    NVSDK_NGX_FeatureRequirement requirement = {};
    NVSDK_NGX_Result result = NVSDK_NGX_VULKAN_GetFeatureRequirements(instance, card, &info, &requirement);
    *reasons = requirement.FeatureSupported;
    return result;
}

// What the device has to be created with. The array belongs to the library.
EXPORT int32_t vectorius_dlss_device_extensions(VkInstance instance, VkPhysicalDevice card, const wchar_t* directory, intptr_t frames, uint32_t* count, VkExtensionProperties** extensions) {
    Common common(directory);
    NVSDK_NGX_FeatureDiscoveryInfo info = discovery(frames ? NVSDK_NGX_Feature_FrameGeneration : NVSDK_NGX_Feature_SuperSampling, directory, common);
    return NVSDK_NGX_VULKAN_GetFeatureDeviceExtensionRequirements(instance, card, &info, count, extensions);
}

// The same, of the instance.
EXPORT int32_t vectorius_dlss_instance_extensions(const wchar_t* directory, intptr_t frames, uint32_t* count, VkExtensionProperties** extensions) {
    Common common(directory);
    NVSDK_NGX_FeatureDiscoveryInfo info = discovery(frames ? NVSDK_NGX_Feature_FrameGeneration : NVSDK_NGX_Feature_SuperSampling, directory, common);
    return NVSDK_NGX_VULKAN_GetFeatureInstanceExtensionRequirements(&info, count, extensions);
}

EXPORT int32_t vectorius_dlss_start(VkInstance instance, VkPhysicalDevice card, VkDevice device, const wchar_t* directory, PFN_vkGetInstanceProcAddr instanceFunctions,
    PFN_vkGetDeviceProcAddr deviceFunctions) {
    Common common(directory);
    NVSDK_NGX_Result result = NVSDK_NGX_VULKAN_Init_with_ProjectID(PROJECT, NVSDK_NGX_ENGINE_TYPE_CUSTOM, ENGINE_VERSION, directory, instance, card, device,
        instanceFunctions, deviceFunctions, &common.info);
    if (NVSDK_NGX_FAILED(result)) {
        return result;
    }
    result = NVSDK_NGX_VULKAN_GetCapabilityParameters(&capabilities);
    if (NVSDK_NGX_FAILED(result)) {
        capabilities = nullptr;
        NVSDK_NGX_VULKAN_Shutdown1(device);
    }
    return result;
}

// Once it has started.
EXPORT int32_t vectorius_dlss_available(intptr_t frames) {
    int available = 0;
    NVSDK_NGX_Result result = capabilities->Get(frames ? NVSDK_NGX_Parameter_FrameGeneration_Available : NVSDK_NGX_Parameter_SuperSampling_Available, &available);
    if (NVSDK_NGX_SUCCEED(result) && !available) {
        int why = 0;
        capabilities->Get(frames ? NVSDK_NGX_Parameter_FrameGeneration_FeatureInitResult : NVSDK_NGX_Parameter_SuperSampling_FeatureInitResult, &why);
        return why != NVSDK_NGX_Result_Success && why != 0 ? why : NVSDK_NGX_Result_FAIL_FeatureNotSupported;
    }
    return result;
}

// Once nothing of it is left and before the device goes.
EXPORT int32_t vectorius_dlss_stop(VkDevice device) {
    NVSDK_NGX_VULKAN_DestroyParameters(capabilities);
    capabilities = nullptr;
    return NVSDK_NGX_VULKAN_Shutdown1(device);
}

struct Sizes {
    uint32_t renderWidth;
    uint32_t renderHeight;
    uint32_t width;
    uint32_t height;
    int32_t quality;
};

EXPORT int32_t vectorius_dlss_create(VkDevice device, VkCommandBuffer commands, const Sizes* sizes, NVSDK_NGX_Handle** handle) {
    NVSDK_NGX_DLSS_Create_Params parameters = {};
    parameters.Feature.InWidth = sizes->renderWidth;
    parameters.Feature.InHeight = sizes->renderHeight;
    parameters.Feature.InTargetWidth = sizes->width;
    parameters.Feature.InTargetHeight = sizes->height;
    parameters.Feature.InPerfQualityValue = (NVSDK_NGX_PerfQuality_Value) sizes->quality;
    parameters.InFeatureCreateFlags = NVSDK_NGX_DLSS_Feature_Flags_MVLowRes | NVSDK_NGX_DLSS_Feature_Flags_DepthInverted;
    return NGX_VULKAN_CREATE_DLSS_EXT1(device, commands, 1, 1, handle, capabilities, &parameters);
}

EXPORT int32_t vectorius_dlss_record(VkCommandBuffer commands, NVSDK_NGX_Handle* handle, const Frame* frame) {
    NVSDK_NGX_Resource_VK color = resource(frame->color, false);
    NVSDK_NGX_Resource_VK depth = resource(frame->depth, false);
    NVSDK_NGX_Resource_VK velocity = resource(frame->velocity, false);
    NVSDK_NGX_Resource_VK reactive = resource(frame->reactive, false);
    NVSDK_NGX_Resource_VK output = resource(frame->output, true);
    NVSDK_NGX_VK_DLSS_Eval_Params parameters = {};
    parameters.Feature.pInColor = &color;
    parameters.Feature.pInOutput = &output;
    parameters.pInDepth = &depth;
    parameters.pInMotionVectors = &velocity;
    parameters.pInBiasCurrentColorMask = &reactive;
    parameters.InJitterOffsetX = frame->jitterX;
    parameters.InJitterOffsetY = frame->jitterY;
    parameters.InMVScaleX = frame->velocityScaleX;
    parameters.InMVScaleY = frame->velocityScaleY;
    parameters.InFrameTimeDeltaInMsec = frame->milliseconds;
    parameters.InReset = frame->reset;
    parameters.InRenderSubrectDimensions = {frame->color.width, frame->color.height};
    return NGX_VULKAN_EVALUATE_DLSS_EXT(commands, handle, capabilities, &parameters);
}

// Only once the card is done with it.
EXPORT int32_t vectorius_dlss_release(NVSDK_NGX_Handle* handle) {
    return NVSDK_NGX_VULKAN_ReleaseFeature(handle);
}

// Pictures between frames.

struct Middle {
    Image color;
    Image depth;
    Image velocity;
    Image output;
    float velocityScale[2];
    float cameraViewToClip[4][4];
    float clipToCameraView[4][4];
    float clipToPrevClip[4][4];
    float prevClipToClip[4][4];
    float position[3];
    float up[3];
    float right[3];
    float forward[3];
    float nearPlane;
    float farPlane;
    float fov;
    float aspect;
    int32_t reset;
};
static_assert(sizeof(Middle) == 464, "the Java side counts on this");

struct MiddleSize {
    uint32_t width;
    uint32_t height;
    int32_t format;
};

// NVIDIA recommends parameters of its own for each feature, as they stay from one call to the next.
struct Frames {
    NVSDK_NGX_Handle* handle;
    NVSDK_NGX_Parameter* parameters;
};

EXPORT int32_t vectorius_dlss_frames_create(VkCommandBuffer commands, const MiddleSize* size, Frames** made) {
    Frames* frames = new Frames();
    NVSDK_NGX_Result result = NVSDK_NGX_VULKAN_AllocateParameters(&frames->parameters);
    if (NVSDK_NGX_SUCCEED(result)) {
        NVSDK_NGX_DLSSG_Create_Params parameters = {};
        parameters.Width = size->width;
        parameters.Height = size->height;
        parameters.NativeBackbufferFormat = size->format;
        parameters.RenderWidth = size->width;
        parameters.RenderHeight = size->height;
        // The helper of NVIDIA leaves these out.
        NVSDK_NGX_Parameter_SetUI(frames->parameters, NVSDK_NGX_DLSSG_Parameter_DynamicResolution, 0);
        NVSDK_NGX_Parameter_SetUI(frames->parameters, NVSDK_NGX_DLSSG_Parameter_InternalWidth, size->width);
        NVSDK_NGX_Parameter_SetUI(frames->parameters, NVSDK_NGX_DLSSG_Parameter_InternalHeight, size->height);
        result = NGX_VK_CREATE_DLSSG(commands, 0, 0, &frames->handle, frames->parameters, &parameters);
        if (NVSDK_NGX_FAILED(result)) {
            NVSDK_NGX_VULKAN_DestroyParameters(frames->parameters);
        }
    }
    if (NVSDK_NGX_FAILED(result)) {
        delete frames;
        return result;
    }
    *made = frames;
    return result;
}

EXPORT int32_t vectorius_dlss_frames_record(VkCommandBuffer commands, Frames* frames, const Middle* middle) {
    NVSDK_NGX_Resource_VK color = resource(middle->color, false);
    NVSDK_NGX_Resource_VK depth = resource(middle->depth, false);
    NVSDK_NGX_Resource_VK velocity = resource(middle->velocity, false);
    NVSDK_NGX_Resource_VK output = resource(middle->output, true);
    NVSDK_NGX_VK_DLSSG_Eval_Params images = {};
    images.pBackbuffer = &color;
    images.pDepth = &depth;
    images.pMVecs = &velocity;
    // There is no interface on it yet.
    images.pHudless = &color;
    images.pOutputInterpFrame = &output;

    NVSDK_NGX_DLSSG_Opt_Eval_Params parameters = {};
    std::memcpy(parameters.cameraViewToClip, middle->cameraViewToClip, sizeof(parameters.cameraViewToClip));
    std::memcpy(parameters.clipToCameraView, middle->clipToCameraView, sizeof(parameters.clipToCameraView));
    std::memcpy(parameters.clipToPrevClip, middle->clipToPrevClip, sizeof(parameters.clipToPrevClip));
    std::memcpy(parameters.prevClipToClip, middle->prevClipToClip, sizeof(parameters.prevClipToClip));
    for (int i = 0; i < 4; i++) {
        parameters.clipToLensClip[i][i] = 1;
    }
    std::memcpy(parameters.mvecScale, middle->velocityScale, sizeof(parameters.mvecScale));
    std::memcpy(parameters.cameraPos, middle->position, sizeof(parameters.cameraPos));
    std::memcpy(parameters.cameraUp, middle->up, sizeof(parameters.cameraUp));
    std::memcpy(parameters.cameraRight, middle->right, sizeof(parameters.cameraRight));
    std::memcpy(parameters.cameraFwd, middle->forward, sizeof(parameters.cameraFwd));
    parameters.cameraNear = middle->nearPlane;
    parameters.cameraFar = middle->farPlane;
    parameters.cameraFOV = middle->fov;
    parameters.cameraAspectRatio = middle->aspect;
    parameters.depthInverted = true;
    parameters.cameraMotionIncluded = true;
    parameters.motionVectorsDilated = true;
    // All of them count. With 0 here, what stands still would not.
    parameters.motionVectorsInvalidValue = FLT_MAX;
    parameters.reset = middle->reset != 0;
    return NGX_VK_EVALUATE_DLSSG(commands, frames->handle, frames->parameters, &images, &parameters);
}

// Only once the card is done with it.
EXPORT int32_t vectorius_dlss_frames_release(Frames* frames) {
    NVSDK_NGX_Result result = NVSDK_NGX_VULKAN_ReleaseFeature(frames->handle);
    NVSDK_NGX_VULKAN_DestroyParameters(frames->parameters);
    delete frames;
    return result;
}
