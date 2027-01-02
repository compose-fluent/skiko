#ifdef SK_DIRECT3D

#ifdef SKIKO_WINUI_MINGW
#ifndef __REQUIRED_RPCNDR_H_VERSION__
#define __REQUIRED_RPCNDR_H_VERSION__ 475
#endif
#ifndef _In_count_
#define _In_count_(size)
#endif
#ifndef _In_opt_count_
#define _In_opt_count_(size)
#endif
#include <windows.h>
#include <ole2.h>
#else
#include <Windows.h>
#endif

#include <d3d12.h>
#include <dxgi1_4.h>
#include <dxgi1_6.h>
#ifndef SKIKO_WINUI_MINGW
#include <jni.h>
#include <string>
#endif
#include <stdio.h>
#include <string.h>
#include <stdint.h>
#ifndef SKIKO_WINUI_UWP
#include <vector>
#endif

#include <wrl/client.h>

// ABI prefixes through CreateCompositionSurfaceForSwapChain. Windows App SDK
// Microsoft.UI.Composition.Interop.h adds CreateGraphicsDevice before both methods.
struct WinUICompositorSwapChainInterop : IUnknown {
    virtual HRESULT STDMETHODCALLTYPE CreateGraphicsDevice(IUnknown *, IUnknown **) = 0;
    virtual HRESULT STDMETHODCALLTYPE CreateCompositionSurfaceForHandle(HANDLE, IUnknown **) = 0;
    virtual HRESULT STDMETHODCALLTYPE CreateCompositionSurfaceForSwapChain(IUnknown *, IUnknown **) = 0;
};

// Windows SDK windows.ui.composition.interop.h puts CreateGraphicsDevice last.
struct UwpCompositorInterop : IUnknown {
    virtual HRESULT STDMETHODCALLTYPE CreateCompositionSurfaceForHandle(HANDLE, IUnknown **) = 0;
    virtual HRESULT STDMETHODCALLTYPE CreateCompositionSurfaceForSwapChain(IUnknown *, IUnknown **) = 0;
};

#ifdef SKIKO_WINUI_MINGW
extern "C" const char* uloc_getDefault_skiko() {
    static char localeName[LOCALE_NAME_MAX_LENGTH * 4] = "en-US";
    static const bool initialized = [] {
        wchar_t wideLocaleName[LOCALE_NAME_MAX_LENGTH] = {};
        int wideLength = GetUserDefaultLocaleName(wideLocaleName, LOCALE_NAME_MAX_LENGTH);
        if (wideLength > 0) {
            int utf8Length = WideCharToMultiByte(
                CP_UTF8,
                0,
                wideLocaleName,
                -1,
                localeName,
                sizeof(localeName),
                nullptr,
                nullptr
            );
            if (utf8Length <= 0) {
                strcpy(localeName, "en-US");
            }
        }
        return true;
    }();
    (void)initialized;
    return localeName;
}

extern "C" int uloc_toLanguageTag_skiko(const char* localeId, char* buffer, int size, bool, void*) {
    const char* tag = (localeId != nullptr && localeId[0] != '\0') ? localeId : "en-US";
    int length = static_cast<int>(strlen(tag));
    if (buffer != nullptr && size > 0) {
        int copied = length < size - 1 ? length : size - 1;
        if (copied > 0) {
            memcpy(buffer, tag, copied);
        }
        buffer[copied] = '\0';
        return copied;
    }
    return length;
}

static const IID SKIKO_IID_ID3D12Device = {
    0x189819f1,
    0x1db6,
    0x4b57,
    {0xbe, 0x54, 0x18, 0x21, 0x33, 0x9b, 0x85, 0xf7}
};
static const IID SKIKO_IID_ID3D12CommandQueue = {
    0x0ec870a6,
    0x5d7e,
    0x4c22,
    {0x8c, 0xfc, 0x5b, 0xaa, 0xe0, 0x76, 0x16, 0xed}
};
static const IID SKIKO_IID_ID3D12Fence = {
    0x0a753dcf,
    0xc4d8,
    0x4b91,
    {0xad, 0xf6, 0xbe, 0x5a, 0x60, 0xd9, 0x5a, 0x76}
};
static const IID SKIKO_IID_ID3D12Resource = {
    0x696442be,
    0xa72e,
    0x4059,
    {0xbc, 0x79, 0x5b, 0x5c, 0x98, 0x04, 0x0f, 0xad}
};
static const IID SKIKO_IID_IDXGISwapChain3 = {
    0x94d99bdb,
    0xf1f8,
    0x4ab0,
    {0xb2, 0x36, 0x7d, 0xa0, 0x17, 0x0e, 0xda, 0xb1}
};
static const IID SKIKO_IID_IDXGIFactory6 = {
    0xc1b6694f,
    0xff09,
    0x44a9,
    {0xb0, 0x3c, 0x77, 0x90, 0x0a, 0x0a, 0x1d, 0x17}
};
static const IID SKIKO_IID_IDXGIAdapter1 = {
    0x29038f61,
    0x3839,
    0x4626,
    {0x91, 0xfd, 0x08, 0x68, 0x79, 0x01, 0x1a, 0x05}
};

enum SkikoWinUIGpuPreference {
    SkikoWinUIGpuPreferenceUnspecified = 0,
    SkikoWinUIGpuPreferenceMinimumPower = 1,
    SkikoWinUIGpuPreferenceHighPerformance = 2
};

struct SkikoIDXGIFactory6 : IDXGIFactory5 {
    virtual HRESULT STDMETHODCALLTYPE EnumAdapterByGpuPreference(
        UINT Adapter,
        SkikoWinUIGpuPreference GpuPreference,
        REFIID riid,
        void **ppvAdapter
    ) = 0;
};
#endif

extern "C" HRESULT D3D12CreateDevice(
    IUnknown *pAdapter,
    D3D_FEATURE_LEVEL MinimumFeatureLevel,
    REFIID riid,
    void **ppDevice);

extern "C" HRESULT CreateDXGIFactory1(
    REFIID riid,
    void **ppFactory);

extern "C" HRESULT CreateDXGIFactory2(
    UINT Flags,
    REFIID riid,
    void **ppFactory);

namespace {
    const int WinUIBuffersCount = 2;
#ifdef SKIKO_WINUI_MINGW
    thread_local char lastErrorMessage[512] = {};

    void clearLastError() {
        lastErrorMessage[0] = '\0';
    }

    void setLastErrorMessage(const char *operation, const char *message) {
        snprintf(lastErrorMessage, sizeof(lastErrorMessage), "%s failed: %s", operation, message);
    }

    void setLastErrorMessage(const char *operation, const char *message, HRESULT result) {
        snprintf(
            lastErrorMessage,
            sizeof(lastErrorMessage),
            "%s failed: %s returned HRESULT 0x%08lX",
            operation,
            message,
            static_cast<unsigned long>(result)
        );
    }

    void setLastWindowsErrorMessage(const char *operation, const char *message, DWORD errorCode) {
        snprintf(
            lastErrorMessage,
            sizeof(lastErrorMessage),
            "%s failed: %s returned Windows error %lu",
            operation,
            message,
            static_cast<unsigned long>(errorCode)
        );
    }
#else
    void clearLastError() {
    }
#endif

    HRESULT createD3D12Device(
        IUnknown *adapter,
        D3D_FEATURE_LEVEL minimumFeatureLevel,
        REFIID riid,
        void **device
    ) {
        return D3D12CreateDevice(adapter, minimumFeatureLevel, riid, device);
    }

    HRESULT createD3D12Device(
        IUnknown *adapter,
        D3D_FEATURE_LEVEL minimumFeatureLevel,
        ID3D12Device **device
    ) {
#ifdef SKIKO_WINUI_MINGW
        return createD3D12Device(
            adapter,
            minimumFeatureLevel,
            SKIKO_IID_ID3D12Device,
            reinterpret_cast<void **>(device)
        );
#else
        return createD3D12Device(
            adapter,
            minimumFeatureLevel,
            _uuidof(ID3D12Device),
            reinterpret_cast<void **>(device)
        );
#endif
    }

#ifdef SKIKO_WINUI_MINGW
    HRESULT createFenceRaw(
        ID3D12Device *device,
        UINT64 initialValue,
        D3D12_FENCE_FLAGS flags,
        ID3D12Fence **fence
    ) {
        return device->CreateFence(
            initialValue,
            flags,
            SKIKO_IID_ID3D12Fence,
            reinterpret_cast<void **>(fence)
        );
    }

    HRESULT getSwapChainBufferRaw(
        IDXGISwapChain3 *swapChain,
        UINT index,
        ID3D12Resource **resource
    ) {
        return swapChain->GetBuffer(
            index,
            SKIKO_IID_ID3D12Resource,
            reinterpret_cast<void **>(resource)
        );
    }

    HRESULT querySwapChain3Raw(
        IDXGISwapChain1 *swapChain,
        IDXGISwapChain3 **swapChain3
    ) {
        return swapChain->QueryInterface(
            SKIKO_IID_IDXGISwapChain3,
            reinterpret_cast<void **>(swapChain3)
        );
    }
#endif

    HRESULT createCommandQueue(
        ID3D12Device *device,
        const D3D12_COMMAND_QUEUE_DESC *desc,
        ID3D12CommandQueue **queue
    ) {
#ifdef SKIKO_WINUI_MINGW
        return device->CreateCommandQueue(
            desc,
            SKIKO_IID_ID3D12CommandQueue,
            reinterpret_cast<void **>(queue)
        );
#else
        return device->CreateCommandQueue(desc, IID_PPV_ARGS(queue));
#endif
    }

    HRESULT createFence(
        ID3D12Device *device,
        UINT64 initialValue,
        D3D12_FENCE_FLAGS flags,
        ID3D12Fence **fence
    ) {
#ifdef SKIKO_WINUI_MINGW
        return device->CreateFence(
            initialValue,
            flags,
            SKIKO_IID_ID3D12Fence,
            reinterpret_cast<void **>(fence)
        );
#else
        return device->CreateFence(initialValue, flags, IID_PPV_ARGS(fence));
#endif
    }

    HRESULT getSwapChainBuffer(
        IDXGISwapChain3 *swapChain,
        UINT index,
        ID3D12Resource **resource
    ) {
#ifdef SKIKO_WINUI_MINGW
        return swapChain->GetBuffer(
            index,
            SKIKO_IID_ID3D12Resource,
            reinterpret_cast<void **>(resource)
        );
#else
        return swapChain->GetBuffer(index, IID_PPV_ARGS(resource));
#endif
    }

    HRESULT querySwapChain3(
        IDXGISwapChain1 *swapChain,
        IDXGISwapChain3 **swapChain3
    ) {
#ifdef SKIKO_WINUI_MINGW
        return swapChain->QueryInterface(
            SKIKO_IID_IDXGISwapChain3,
            reinterpret_cast<void **>(swapChain3)
        );
#else
        return swapChain->QueryInterface(IID_PPV_ARGS(swapChain3));
#endif
    }

    template <typename T>
    T fromNativePointer(void *pointer) {
        return reinterpret_cast<T>(pointer);
    }

    template <typename T>
    void *toNativePointer(T pointer) {
        return reinterpret_cast<void *>(pointer);
    }

#ifndef SKIKO_WINUI_MINGW
    template <typename T>
    T fromJavaPointer(jlong pointer) {
        return reinterpret_cast<T>(static_cast<intptr_t>(pointer));
    }

    template <typename T>
    jlong toJavaPointer(T pointer) {
        return static_cast<jlong>(reinterpret_cast<intptr_t>(pointer));
    }

    void throwWinUIException(JNIEnv *env, const char *function, const char *message) {
        char fullMessage[768];
        snprintf(fullMessage, sizeof(fullMessage) - 1, "%s: %s", function, message);
        jclass exceptionClass = env->FindClass("org/jetbrains/skiko/winui/WinUIRenderException");
        if (exceptionClass == nullptr) {
            env->ExceptionClear();
            exceptionClass = env->FindClass("java/lang/IllegalStateException");
        }
        if (exceptionClass != nullptr) {
            env->ThrowNew(exceptionClass, fullMessage);
        }
    }

#endif

    constexpr bool isDeviceLoss(HRESULT result) {
        return result == DXGI_ERROR_DEVICE_REMOVED || result == DXGI_ERROR_DEVICE_RESET ||
            result == DXGI_ERROR_DRIVER_INTERNAL_ERROR;
    }

    static_assert(isDeviceLoss(DXGI_ERROR_DEVICE_REMOVED) && isDeviceLoss(DXGI_ERROR_DEVICE_RESET) &&
                  isDeviceLoss(DXGI_ERROR_DRIVER_INTERNAL_ERROR) && !isDeviceLoss(DXGI_ERROR_INVALID_CALL) &&
                  !isDeviceLoss(S_OK));

    class WinUIDirectXDevice {
    public:
        Microsoft::WRL::ComPtr<IDXGIAdapter1> adapter;
        Microsoft::WRL::ComPtr<ID3D12Device> device;
        Microsoft::WRL::ComPtr<ID3D12CommandQueue> queue;
        Microsoft::WRL::ComPtr<IDXGISwapChain3> swapChain;
        Microsoft::WRL::ComPtr<ID3D12Resource> buffers[WinUIBuffersCount];
        Microsoft::WRL::ComPtr<ID3D12Fence> fence;
        uint64_t fenceValues[WinUIBuffersCount]{};
        uint64_t nextFenceValue = 0;
        HANDLE fenceEvent = NULL;
        unsigned int bufferIndex = 0;

        bool lost = false;

        bool checkDevice(HRESULT result = S_OK) {
            lost = lost || isDeviceLoss(result) || device->GetDeviceRemovedReason() != S_OK;
            return !lost && SUCCEEDED(result);
        }

        bool waitForFence(uint64_t value) {
            if (!checkDevice()) return false;
            if (!value) return true;
            const UINT64 completed = fence->GetCompletedValue();
            if (completed == UINT64_MAX) return checkDevice(DXGI_ERROR_DEVICE_REMOVED);
            if (completed >= value) return checkDevice();
            if (!checkDevice(fence->SetEventOnCompletion(value, fenceEvent))) return false;
            // Recheck removal even if the driver never signals the event.
            while (checkDevice()) {
                DWORD wait = WaitForSingleObjectEx(fenceEvent, 100, FALSE);
                if (wait != WAIT_TIMEOUT) return wait == WAIT_OBJECT_0 && checkDevice();
            }
            return false;
        }

        ~WinUIDirectXDevice() {
            waitForFence(nextFenceValue);
            if (fenceEvent != NULL) {
                CloseHandle(fenceEvent);
            }
            for (int i = 0; i < WinUIBuffersCount; i++) {
                buffers[i].Reset();
            }
            fence.Reset();
            swapChain.Reset();
            queue.Reset();
            device.Reset();
            adapter.Reset();
        }
    };

    bool createSwapChainForComposition(
        WinUIDirectXDevice *device,
        UINT width,
        UINT height,
        bool transparent,
        DXGI_FORMAT format,
        IDXGISwapChain1 **swapChain1
    ) {
        Microsoft::WRL::ComPtr<IDXGIFactory4> swapChainFactory4;
        if (FAILED(CreateDXGIFactory2(0, IID_PPV_ARGS(&swapChainFactory4)))) {
            return false;
        }

        DXGI_SWAP_CHAIN_DESC1 swapChainDesc = {};
        swapChainDesc.Width = width;
        swapChainDesc.Height = height;
        swapChainDesc.Format = format;
        swapChainDesc.SampleDesc.Count = 1;
        swapChainDesc.SampleDesc.Quality = 0;
        swapChainDesc.BufferUsage = DXGI_USAGE_RENDER_TARGET_OUTPUT;
        swapChainDesc.BufferCount = WinUIBuffersCount;
        swapChainDesc.Scaling = DXGI_SCALING_STRETCH;
        swapChainDesc.SwapEffect = DXGI_SWAP_EFFECT_FLIP_DISCARD;
        swapChainDesc.AlphaMode = transparent ? DXGI_ALPHA_MODE_PREMULTIPLIED : DXGI_ALPHA_MODE_IGNORE;

        return SUCCEEDED(swapChainFactory4->CreateSwapChainForComposition(
            device->queue.Get(),
            &swapChainDesc,
            nullptr,
            swapChain1
        ));
    }

    // Negative preference is reserved for explicit software rendering.
    IDXGIAdapter1 *warpAdapter(IDXGIFactory4 *factory) {
        IDXGIAdapter1 *adapter = nullptr;
        HRESULT hr = factory->EnumWarpAdapter(IID_PPV_ARGS(&adapter));
#ifdef SKIKO_WINUI_MINGW
        if (FAILED(hr)) setLastErrorMessage(__FUNCTION__, "EnumWarpAdapter", hr);
#endif
        return SUCCEEDED(hr) ? adapter : nullptr;
    }

    bool isHardware(IDXGIAdapter1 *adapter) {
        DXGI_ADAPTER_DESC1 desc = {};
        // MinGW's DXGI headers omit DXGI_ADAPTER_FLAG_SOFTWARE.
        constexpr UINT softwareFlag = 2;
        return SUCCEEDED(adapter->GetDesc1(&desc)) && !(desc.Flags & softwareFlag);
    }
}

static bool isHdr(const DXGI_OUTPUT_DESC1 &desc) {
    return desc.ColorSpace == DXGI_COLOR_SPACE_RGB_FULL_G2084_NONE_P2020;
}

static bool preferredOutput(void *devicePtr, DXGI_OUTPUT_DESC1 &selected) {
    auto *device = static_cast<WinUIDirectXDevice *>(devicePtr);
    if (!device || !isHardware(device->adapter.Get())) return false;
    for (UINT index = 0; ; ++index) {
        Microsoft::WRL::ComPtr<IDXGIOutput> output;
        if (FAILED(device->adapter->EnumOutputs(index, &output))) return selected.AttachedToDesktop;
        Microsoft::WRL::ComPtr<IDXGIOutput6> output6;
        DXGI_OUTPUT_DESC1 desc = {};
        if (FAILED(output->QueryInterface(IID_PPV_ARGS(&output6))) ||
            FAILED(output6->GetDesc1(&desc)) || !desc.AttachedToDesktop) continue;
        if (!selected.AttachedToDesktop || isHdr(desc)) selected = desc;
        if (isHdr(desc)) return true;
    }
}

static float sdrWhiteLevel(const wchar_t *deviceName) {
#ifndef SKIKO_WINUI_UWP
    UINT32 pathCount = 0, modeCount = 0;
    if (GetDisplayConfigBufferSizes(QDC_ONLY_ACTIVE_PATHS, &pathCount, &modeCount) != ERROR_SUCCESS)
        return 80.f;
    std::vector<DISPLAYCONFIG_PATH_INFO> paths(pathCount);
    std::vector<DISPLAYCONFIG_MODE_INFO> modes(modeCount);
    if (QueryDisplayConfig(QDC_ONLY_ACTIVE_PATHS, &pathCount, paths.data(), &modeCount,
                           modes.data(), nullptr) != ERROR_SUCCESS) return 80.f;
    for (UINT32 i = 0; i < pathCount; ++i) {
        const auto &path = paths[i];
        DISPLAYCONFIG_SOURCE_DEVICE_NAME source = {};
        source.header = {DISPLAYCONFIG_DEVICE_INFO_GET_SOURCE_NAME, sizeof(source),
                         path.sourceInfo.adapterId, path.sourceInfo.id};
        if (DisplayConfigGetDeviceInfo(&source.header) != ERROR_SUCCESS ||
            wcscmp(source.viewGdiDeviceName, deviceName) != 0) continue;
#ifdef SKIKO_WINUI_MINGW
        // Kotlin/Native's MinGW headers predate the Windows 10 SDR white level request.
        constexpr auto DISPLAYCONFIG_DEVICE_INFO_GET_SDR_WHITE_LEVEL =
            static_cast<DISPLAYCONFIG_DEVICE_INFO_TYPE>(11);
        struct { DISPLAYCONFIG_DEVICE_INFO_HEADER header; ULONG SDRWhiteLevel; } white = {};
#else
        DISPLAYCONFIG_SDR_WHITE_LEVEL white = {};
#endif
        white.header = {DISPLAYCONFIG_DEVICE_INFO_GET_SDR_WHITE_LEVEL, sizeof(white),
                        path.targetInfo.adapterId, path.targetInfo.id};
        if (DisplayConfigGetDeviceInfo(&white.header) == ERROR_SUCCESS && white.SDRWhiteLevel >= 1000)
            return white.SDRWhiteLevel * 80.f / 1000.f;
    }
#endif
    return 80.f;
}

extern "C" {
    bool skiko_winui_isDeviceLost(void *devicePtr) {
        return !static_cast<WinUIDirectXDevice *>(devicePtr)->checkDevice();
    }

    void *skiko_winui_chooseAdapter(int32_t adapterPriority);
    void *skiko_winui_createDirectXDevice(void *adapterPtr);
    void *skiko_winui_createDirectXDeviceSharing(void *sourceDevicePtr);
    void *skiko_winui_getAdapterPtr(void *devicePtr);
    void *skiko_winui_getDevicePtr(void *devicePtr);
    void *skiko_winui_getQueuePtr(void *devicePtr);
    int64_t skiko_winui_initSwapChain(void *devicePtr, int32_t width, int32_t height,
                                      void *interop, bool uwp, bool transparent);
    bool skiko_winui_createSwapChain(void *, int32_t, int32_t, bool, int32_t);
    int64_t skiko_winui_compositionSurface(void *, void *, bool);
    bool skiko_winui_isHdrOutputSupported(void *);
    bool skiko_winui_getHdrDisplayInfo(void *, float *, wchar_t *);
    bool skiko_winui_initFence(void *devicePtr);
    void *skiko_winui_getBufferResourcePtr(void *devicePtr, int32_t index);
    void skiko_winui_releaseBufferResources(void *devicePtr);
    int32_t skiko_winui_getBufferIndex(void *devicePtr);
    bool skiko_winui_present(void *devicePtr, bool isVsyncEnabled);
    bool skiko_winui_resizeBuffers(void *devicePtr, int32_t width, int32_t height);
    void skiko_winui_disposeDevice(void *devicePtr);
    int32_t skiko_winui_getAdapterName(void *adapterPtr, char *buffer, int32_t bufferSize);
    int64_t skiko_winui_getAdapterMemorySize(void *adapterPtr);
    int32_t skiko_winui_getLastErrorMessage(char *buffer, int32_t bufferSize);
    void skiko_winui_throwRenderExceptionForSmoke(const char *message);

#ifndef SKIKO_WINUI_MINGW
    JNIEXPORT jboolean JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_isDeviceLost(
        JNIEnv *, jobject, jlong devicePtr
    ) {
        return skiko_winui_isDeviceLost(fromJavaPointer<void *>(devicePtr));
    }

    JNIEXPORT jlong JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_chooseNativeAdapter(
        JNIEnv *env,
        jobject,
        jint adapterPriority
    ) {
        return toJavaPointer(skiko_winui_chooseAdapter(adapterPriority));
    }

    JNIEXPORT jlong JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_createDirectXDevice(
        JNIEnv *env,
        jobject,
        jlong adapterPtr
    ) {
        void *device = skiko_winui_createDirectXDevice(
            fromJavaPointer<void *>(adapterPtr)
        );
        if (device == nullptr) {
            throwWinUIException(env, __FUNCTION__, "Failed to create Direct3D device");
        }
        return toJavaPointer(device);
    }

    JNIEXPORT jlong JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_createDirectXDeviceSharing(
        JNIEnv *env,
        jobject,
        jlong sourceDevicePtr
    ) {
        void *device = skiko_winui_createDirectXDeviceSharing(
            fromJavaPointer<void *>(sourceDevicePtr)
        );
        if (device == nullptr) {
            throwWinUIException(env, __FUNCTION__, "Failed to share a Direct3D device");
        }
        return toJavaPointer(device);
    }

    JNIEXPORT jlong JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_getAdapterPtr(
        JNIEnv *,
        jobject,
        jlong devicePtr
    ) {
        return toJavaPointer(skiko_winui_getAdapterPtr(fromJavaPointer<void *>(devicePtr)));
    }

    JNIEXPORT jlong JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_getDevicePtr(
        JNIEnv *,
        jobject,
        jlong devicePtr
    ) {
        return toJavaPointer(skiko_winui_getDevicePtr(fromJavaPointer<void *>(devicePtr)));
    }

    JNIEXPORT jlong JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_getQueuePtr(
        JNIEnv *,
        jobject,
        jlong devicePtr
    ) {
        return toJavaPointer(skiko_winui_getQueuePtr(fromJavaPointer<void *>(devicePtr)));
    }

    JNIEXPORT jboolean JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_createSwapChain(
        JNIEnv *, jobject, jlong device, jint width, jint height, jboolean transparent, jint format
    ) {
        return skiko_winui_createSwapChain(fromJavaPointer<void *>(device), width, height, transparent, format);
    }

    JNIEXPORT jlong JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_compositionSurface(
        JNIEnv *, jobject, jlong device, jlong interop, jboolean uwp
    ) {
        return skiko_winui_compositionSurface(fromJavaPointer<void *>(device), fromJavaPointer<void *>(interop), uwp);
    }

    JNIEXPORT jboolean JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_queryHdrDisplayInfo(
        JNIEnv *env, jobject, jlong device, jfloatArray values, jcharArray name) {
        float data[6];
        wchar_t deviceName[32];
        if (!skiko_winui_getHdrDisplayInfo(fromJavaPointer<void *>(device), data, deviceName)) return false;
        env->SetFloatArrayRegion(values, 0, 6, data);
        env->SetCharArrayRegion(name, 0, 32, reinterpret_cast<const jchar *>(deviceName));
        return true;
    }

    JNIEXPORT jboolean JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_isHdrOutputSupported(
        JNIEnv *, jobject, jlong device
    ) {
        return skiko_winui_isHdrOutputSupported(fromJavaPointer<void *>(device));
    }

    JNIEXPORT jlong JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_initSwapChain(
        JNIEnv *env,
        jobject,
        jlong devicePtr,
        jint width,
        jint height,
        jlong interop,
        jboolean uwp,
        jboolean transparent
    ) {
        auto surface = skiko_winui_initSwapChain(fromJavaPointer<void *>(devicePtr), width, height,
                                                 fromJavaPointer<void *>(interop), uwp, transparent);
        if (!surface) throwWinUIException(env, __FUNCTION__, "Failed to initialize composition surface");
        return surface;
    }

    JNIEXPORT void JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_initFence(
        JNIEnv *env,
        jobject,
        jlong devicePtr
    ) {
        if (!skiko_winui_initFence(fromJavaPointer<void *>(devicePtr))) {
            throwWinUIException(env, __FUNCTION__, "Failed to initialize D3D12 fence");
        }
    }

    JNIEXPORT jlong JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_getBufferResourcePtr(
        JNIEnv *env,
        jobject,
        jlong devicePtr,
        jint index
    ) {
        void *resource = skiko_winui_getBufferResourcePtr(fromJavaPointer<void *>(devicePtr), index);
        if (resource == nullptr) {
            throwWinUIException(env, __FUNCTION__, "Failed to get swap chain back buffer resource");
        }
        return toJavaPointer(resource);
    }

    JNIEXPORT jint JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_getBufferIndex(
        JNIEnv *env,
        jobject,
        jlong devicePtr
    ) {
        return skiko_winui_getBufferIndex(fromJavaPointer<void *>(devicePtr));
    }

    JNIEXPORT void JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_releaseBufferResources(
        JNIEnv *,
        jobject,
        jlong devicePtr
    ) {
        skiko_winui_releaseBufferResources(fromJavaPointer<void *>(devicePtr));
    }

    JNIEXPORT void JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_present(
        JNIEnv *env,
        jobject,
        jlong devicePtr,
        jboolean isVsyncEnabled
    ) {
        if (!skiko_winui_present(fromJavaPointer<void *>(devicePtr), isVsyncEnabled)) {
            throwWinUIException(env, __FUNCTION__, "Failed to present swap chain");
        }
    }

    JNIEXPORT void JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_resizeBuffers(
        JNIEnv *env,
        jobject,
        jlong devicePtr,
        jint width,
        jint height
    ) {
        if (!skiko_winui_resizeBuffers(fromJavaPointer<void *>(devicePtr), width, height)) {
            throwWinUIException(env, __FUNCTION__, "Failed to resize swap chain buffers");
        }
    }

    JNIEXPORT void JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_disposeDevice(
        JNIEnv *,
        jobject,
        jlong devicePtr
    ) {
        skiko_winui_disposeDevice(fromJavaPointer<void *>(devicePtr));
    }

    JNIEXPORT jstring JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_getAdapterName(
        JNIEnv *env,
        jobject,
        jlong adapterPtr
    ) {
        int32_t requiredSize = skiko_winui_getAdapterName(fromJavaPointer<void *>(adapterPtr), nullptr, 0);
        if (requiredSize <= 0) {
            return env->NewStringUTF("");
        }
        std::string name(static_cast<size_t>(requiredSize + 1), '\0');
        skiko_winui_getAdapterName(
            fromJavaPointer<void *>(adapterPtr),
            name.data(),
            requiredSize + 1
        );
        return env->NewStringUTF(name.c_str());
    }

    JNIEXPORT jlong JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_getAdapterMemorySize(
        JNIEnv *,
        jobject,
        jlong adapterPtr
    ) {
        return static_cast<jlong>(skiko_winui_getAdapterMemorySize(fromJavaPointer<void *>(adapterPtr)));
    }

    JNIEXPORT jstring JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_getLastErrorMessage(
        JNIEnv *env,
        jobject
    ) {
        int32_t requiredSize = skiko_winui_getLastErrorMessage(nullptr, 0);
        if (requiredSize <= 0) {
            return env->NewStringUTF("");
        }
        std::string message(static_cast<size_t>(requiredSize + 1), '\0');
        skiko_winui_getLastErrorMessage(message.data(), requiredSize + 1);
        return env->NewStringUTF(message.c_str());
    }

    JNIEXPORT void JNICALL Java_org_jetbrains_skiko_winui_WinUISkiaLayerNative_throwRenderExceptionForSmoke(
        JNIEnv *env,
        jobject,
        jstring message
    ) {
        const char *rawMessage = env->GetStringUTFChars(message, nullptr);
        if (rawMessage == nullptr) {
            return;
        }
        throwWinUIException(env, __FUNCTION__, rawMessage);
        env->ReleaseStringUTFChars(message, rawMessage);
    }
#endif

    void *skiko_winui_chooseAdapter(int32_t adapterPriority) {
        clearLastError();
        Microsoft::WRL::ComPtr<IDXGIFactory4> deviceFactory;
        HRESULT factoryResult = CreateDXGIFactory1(IID_PPV_ARGS(&deviceFactory));
        if (FAILED(factoryResult)) {
#ifdef SKIKO_WINUI_MINGW
            setLastErrorMessage(__FUNCTION__, "CreateDXGIFactory1", factoryResult);
#endif
            return nullptr;
        }

        if (adapterPriority < 0) return warpAdapter(deviceFactory.Get());

#ifdef SKIKO_WINUI_MINGW
        Microsoft::WRL::ComPtr<SkikoIDXGIFactory6> factory6;
        deviceFactory->QueryInterface(SKIKO_IID_IDXGIFactory6, reinterpret_cast<void **>(factory6.GetAddressOf()));
#else
        Microsoft::WRL::ComPtr<IDXGIFactory6> factory6;
        deviceFactory->QueryInterface(IID_PPV_ARGS(&factory6));
#endif
        for (UINT index = 0;; ++index) {
            Microsoft::WRL::ComPtr<IDXGIAdapter1> adapter;
            HRESULT hr;
            if (factory6) {
#ifdef SKIKO_WINUI_MINGW
                hr = factory6->EnumAdapterByGpuPreference(index, static_cast<SkikoWinUIGpuPreference>(adapterPriority),
                    SKIKO_IID_IDXGIAdapter1, reinterpret_cast<void **>(adapter.GetAddressOf()));
#else
                hr = factory6->EnumAdapterByGpuPreference(index, static_cast<DXGI_GPU_PREFERENCE>(adapterPriority),
                    IID_PPV_ARGS(&adapter));
#endif
            } else {
                hr = deviceFactory->EnumAdapters1(index, &adapter);
            }
            if (FAILED(hr)) break;
            if (isHardware(adapter.Get()) && SUCCEEDED(createD3D12Device(adapter.Get(), D3D_FEATURE_LEVEL_11_0, nullptr))) {
                return adapter.Detach();
            }
        }
        return warpAdapter(deviceFactory.Get());
    }

    void *skiko_winui_createDirectXDevice(
        void *adapterPtr
    ) {
        clearLastError();
        if (adapterPtr == nullptr) {
#ifdef SKIKO_WINUI_MINGW
            setLastErrorMessage(__FUNCTION__, "Adapter pointer is null");
#endif
            return nullptr;
        }

        Microsoft::WRL::ComPtr<IDXGIAdapter1> adapter;
        adapter.Attach(fromNativePointer<IDXGIAdapter1 *>(adapterPtr));

        Microsoft::WRL::ComPtr<ID3D12Device> d3dDevice;
        Microsoft::WRL::ComPtr<ID3D12CommandQueue> queue;
        D3D12_COMMAND_QUEUE_DESC queueDesc = {};
        queueDesc.Type = D3D12_COMMAND_LIST_TYPE_DIRECT;
        auto initialize = [&]() {
            HRESULT hr = createD3D12Device(adapter.Get(), D3D_FEATURE_LEVEL_11_0, d3dDevice.ReleaseAndGetAddressOf());
            if (FAILED(hr)) return hr;
            return createCommandQueue(d3dDevice.Get(), &queueDesc, queue.ReleaseAndGetAddressOf());
        };
        HRESULT hr = initialize();
        // Capability probes can succeed even when actual device/queue creation fails.
        if (FAILED(hr) && isHardware(adapter.Get())) {
            adapter.Attach(static_cast<IDXGIAdapter1 *>(skiko_winui_chooseAdapter(-1)));
            if (adapter) hr = initialize();
        }
        if (FAILED(hr)) {
#ifdef SKIKO_WINUI_MINGW
            setLastErrorMessage(__FUNCTION__, "D3D12 device/queue creation", hr);
#endif
            return nullptr;
        }

        WinUIDirectXDevice *result = new WinUIDirectXDevice();
        result->adapter = adapter;
        result->device = d3dDevice;
        result->queue = queue;

        return toNativePointer(result);
    }

    // A device for another layer on the Direct3D device and queue of an existing one: the
    // swap chain, its buffers and the fence are its own, the device and queue are shared.
    void *skiko_winui_createDirectXDeviceSharing(void *sourceDevicePtr) {
        clearLastError();
        WinUIDirectXDevice *source = fromNativePointer<WinUIDirectXDevice *>(sourceDevicePtr);
        if (source == nullptr) {
#ifdef SKIKO_WINUI_MINGW
            setLastErrorMessage(__FUNCTION__, "Source device pointer is null");
#endif
            return nullptr;
        }
        WinUIDirectXDevice *result = new WinUIDirectXDevice();
        result->adapter = source->adapter;
        result->device = source->device;
        result->queue = source->queue;
        return toNativePointer(result);
    }

    void *skiko_winui_getAdapterPtr(void *devicePtr) {
        WinUIDirectXDevice *device = fromNativePointer<WinUIDirectXDevice *>(devicePtr);
        return toNativePointer(device->adapter.Get());
    }

    void *skiko_winui_getDevicePtr(void *devicePtr) {
        WinUIDirectXDevice *device = fromNativePointer<WinUIDirectXDevice *>(devicePtr);
        return toNativePointer(device->device.Get());
    }

    void *skiko_winui_getQueuePtr(void *devicePtr) {
        WinUIDirectXDevice *device = fromNativePointer<WinUIDirectXDevice *>(devicePtr);
        return toNativePointer(device->queue.Get());
    }

    bool skiko_winui_isHdrOutputSupported(void *devicePtr) {
        DXGI_OUTPUT_DESC1 desc = {};
        return preferredOutput(devicePtr, desc) && isHdr(desc);
    }

    bool skiko_winui_getHdrDisplayInfo(void *devicePtr, float *values, wchar_t *name) {
        DXGI_OUTPUT_DESC1 desc = {};
        if (!preferredOutput(devicePtr, desc)) return false;
        values[0] = isHdr(desc) ? 1.f : 0.f;
        values[1] = static_cast<float>(desc.BitsPerColor);
        values[2] = desc.MinLuminance;
        values[3] = desc.MaxLuminance;
        values[4] = desc.MaxFullFrameLuminance;
        values[5] = sdrWhiteLevel(desc.DeviceName);
        memcpy(name, desc.DeviceName, sizeof(desc.DeviceName));
        return true;
    }

    bool skiko_winui_createSwapChain(void *devicePtr, int32_t width, int32_t height,
                                     bool transparent, int32_t dxgiFormat) {
        const auto format = static_cast<DXGI_FORMAT>(dxgiFormat);
        clearLastError();
        WinUIDirectXDevice *device = fromNativePointer<WinUIDirectXDevice *>(devicePtr);
        device->swapChain.Reset();
        Microsoft::WRL::ComPtr<IDXGISwapChain1> swapChain1;
        if (!createSwapChainForComposition(device, static_cast<UINT>(width), static_cast<UINT>(height), transparent, format, &swapChain1)) {
#ifdef SKIKO_WINUI_MINGW
            setLastErrorMessage(__FUNCTION__, "CreateSwapChainForComposition");
#endif
            return false;
        }
#ifdef SKIKO_WINUI_MINGW
        IDXGISwapChain3 *swapChain3Raw = nullptr;
        HRESULT queryResult = querySwapChain3Raw(swapChain1.Get(), &swapChain3Raw);
        if (FAILED(queryResult)) {
            setLastErrorMessage(__FUNCTION__, "QueryInterface(IDXGISwapChain3)", queryResult);
            return false;
        }
        device->swapChain.Attach(swapChain3Raw);
#else
        if (FAILED(querySwapChain3(swapChain1.Get(), &device->swapChain))) {
            return false;
        }
#endif
        if (format != DXGI_FORMAT_R8G8B8A8_UNORM) {
            const auto space = format == DXGI_FORMAT_R16G16B16A16_FLOAT
                ? DXGI_COLOR_SPACE_RGB_FULL_G10_NONE_P709 : DXGI_COLOR_SPACE_RGB_FULL_G22_NONE_P709;
            UINT support = 0;
            if (!device->checkDevice(device->swapChain->CheckColorSpaceSupport(space, &support)) ||
                !(support & DXGI_SWAP_CHAIN_COLOR_SPACE_SUPPORT_FLAG_PRESENT) ||
                !device->checkDevice(device->swapChain->SetColorSpace1(space))) {
                device->swapChain.Reset();
                return false;
            }
        }
        return true;
    }

    int64_t skiko_winui_compositionSurface(void *devicePtr, void *interop, bool uwp) {
        auto *device = static_cast<WinUIDirectXDevice *>(devicePtr);
        // Transfer the single owned COM result to the Kotlin projection.
        IUnknown *surface = nullptr;
        HRESULT hr = uwp
            ? static_cast<UwpCompositorInterop *>(interop)->CreateCompositionSurfaceForSwapChain(device->swapChain.Get(), &surface)
            : static_cast<WinUICompositorSwapChainInterop *>(interop)->CreateCompositionSurfaceForSwapChain(device->swapChain.Get(), &surface);
        if (FAILED(hr)) {
#ifdef SKIKO_WINUI_MINGW
            setLastErrorMessage(__FUNCTION__, "CreateCompositionSurfaceForSwapChain", hr);
#endif
            device->swapChain.Reset();
            return 0;
        }
        return reinterpret_cast<int64_t>(surface);
    }

    int64_t skiko_winui_initSwapChain(void *devicePtr, int32_t width, int32_t height,
                                      void *interop, bool uwp, bool transparent) {
        if (!skiko_winui_createSwapChain(devicePtr, width, height, transparent, DXGI_FORMAT_R8G8B8A8_UNORM)) return 0;
        return skiko_winui_compositionSurface(devicePtr, interop, uwp);
    }

    bool skiko_winui_initFence(void *devicePtr) {
        clearLastError();
        WinUIDirectXDevice *device = fromNativePointer<WinUIDirectXDevice *>(devicePtr);
#ifdef SKIKO_WINUI_MINGW
        ID3D12Fence *fenceRaw = nullptr;
        HRESULT fenceResult = createFenceRaw(device->device.Get(), device->fenceValues[0], D3D12_FENCE_FLAG_NONE, &fenceRaw);
        if (FAILED(fenceResult)) {
            setLastErrorMessage(__FUNCTION__, "ID3D12Device::CreateFence", fenceResult);
            return false;
        }
        device->fence.Attach(fenceRaw);
#else
        if (FAILED(createFence(device->device.Get(), device->fenceValues[0], D3D12_FENCE_FLAG_NONE, &device->fence))) {
            return false;
        }
#endif
        device->fenceEvent = CreateEventExW(nullptr, nullptr, 0, EVENT_MODIFY_STATE | SYNCHRONIZE);
#ifdef SKIKO_WINUI_MINGW
        if (device->fenceEvent == NULL) {
            setLastWindowsErrorMessage(__FUNCTION__, "CreateEventExW", GetLastError());
        }
#endif
        return device->fenceEvent != NULL;
    }

    void *skiko_winui_getBufferResourcePtr(void *devicePtr, int32_t index) {
        clearLastError();
        WinUIDirectXDevice *device = fromNativePointer<WinUIDirectXDevice *>(devicePtr);
        if (index < 0 || index >= WinUIBuffersCount) {
#ifdef SKIKO_WINUI_MINGW
            setLastErrorMessage(__FUNCTION__, "Back buffer index is out of range");
#endif
            return nullptr;
        }
        device->buffers[index].Reset();
        HRESULT bufferResult = getSwapChainBuffer(device->swapChain.Get(), index, &device->buffers[index]);
        if (!device->checkDevice(bufferResult)) {
#ifdef SKIKO_WINUI_MINGW
            setLastErrorMessage(__FUNCTION__, "IDXGISwapChain::GetBuffer", bufferResult);
#endif
            return nullptr;
        }
        return toNativePointer(device->buffers[index].Get());
    }

    void skiko_winui_releaseBufferResources(void *devicePtr) {
        WinUIDirectXDevice *device = fromNativePointer<WinUIDirectXDevice *>(devicePtr);
        if (device == nullptr) {
            return;
        }
        for (int i = 0; i < WinUIBuffersCount; i++) {
            device->buffers[i].Reset();
        }
    }

    int32_t skiko_winui_getBufferIndex(void *devicePtr) {
        WinUIDirectXDevice *device = fromNativePointer<WinUIDirectXDevice *>(devicePtr);
        device->bufferIndex = device->swapChain->GetCurrentBackBufferIndex();
        if (device->bufferIndex >= WinUIBuffersCount || !device->waitForFence(device->fenceValues[device->bufferIndex])) return -1;
        return static_cast<int32_t>(device->bufferIndex);
    }

    bool skiko_winui_present(void *devicePtr, bool isVsyncEnabled) {
        clearLastError();
        WinUIDirectXDevice *device = fromNativePointer<WinUIDirectXDevice *>(devicePtr);
        const UINT64 fenceValue = device->nextFenceValue + 1;
        HRESULT presentResult = device->swapChain->Present(static_cast<int>(isVsyncEnabled), 0);
        if (!device->checkDevice(presentResult)) {
#ifdef SKIKO_WINUI_MINGW
            setLastErrorMessage(__FUNCTION__, "IDXGISwapChain::Present", presentResult);
#endif
            return false;
        }
        HRESULT signalResult = device->queue->Signal(device->fence.Get(), fenceValue);
        // Never publish an unsignaled value: teardown would wait forever.
        if (!device->checkDevice(signalResult)) {
#ifdef SKIKO_WINUI_MINGW
            setLastErrorMessage(__FUNCTION__, "ID3D12CommandQueue::Signal", signalResult);
#endif
            return false;
        }
        device->nextFenceValue = fenceValue;
        device->fenceValues[device->bufferIndex] = fenceValue;
        return true;
    }

    bool skiko_winui_resizeBuffers(void *devicePtr, int32_t width, int32_t height) {
        clearLastError();
        WinUIDirectXDevice *device = fromNativePointer<WinUIDirectXDevice *>(devicePtr);
        // Normally already complete after Skia's synchronous submit releases its references.
        if (!device->waitForFence(device->nextFenceValue)) return false;
        for (int i = 0; i < WinUIBuffersCount; i++) {
            device->buffers[i].Reset();
        }
        HRESULT resizeResult = device->swapChain->ResizeBuffers(
            WinUIBuffersCount,
            width,
            height,
            DXGI_FORMAT_UNKNOWN, // Preserve the negotiated format.
            0
        );
#ifdef SKIKO_WINUI_MINGW
        if (FAILED(resizeResult)) {
            setLastErrorMessage(__FUNCTION__, "IDXGISwapChain::ResizeBuffers", resizeResult);
        }
#endif
        return device->checkDevice(resizeResult);
    }

    void skiko_winui_disposeDevice(void *devicePtr) {
        WinUIDirectXDevice *device = fromNativePointer<WinUIDirectXDevice *>(devicePtr);
        delete device;
    }

    int32_t skiko_winui_getAdapterName(void *adapterPtr, char *buffer, int32_t bufferSize) {
        if (adapterPtr == nullptr) {
            if (buffer != nullptr && bufferSize > 0) {
                buffer[0] = '\0';
            }
            return 0;
        }

        IDXGIAdapter1 *adapter = fromNativePointer<IDXGIAdapter1 *>(adapterPtr);
        DXGI_ADAPTER_DESC1 desc;
        adapter->GetDesc1(&desc);
        int requiredSizeWithNull = WideCharToMultiByte(
            CP_UTF8,
            0,
            desc.Description,
            -1,
            nullptr,
            0,
            nullptr,
            nullptr
        );
        if (requiredSizeWithNull <= 1) {
            if (buffer != nullptr && bufferSize > 0) {
                buffer[0] = '\0';
            }
            return 0;
        }
        if (buffer != nullptr && bufferSize > 0) {
            WideCharToMultiByte(
                CP_UTF8,
                0,
                desc.Description,
                -1,
                buffer,
                bufferSize,
                nullptr,
                nullptr
            );
            buffer[bufferSize - 1] = '\0';
        }
        return static_cast<int32_t>(requiredSizeWithNull - 1);
    }

    int64_t skiko_winui_getAdapterMemorySize(void *adapterPtr) {
        if (adapterPtr == nullptr) {
            return 0;
        }

        IDXGIAdapter1 *adapter = fromNativePointer<IDXGIAdapter1 *>(adapterPtr);
        DXGI_ADAPTER_DESC1 desc;
        adapter->GetDesc1(&desc);
        return static_cast<int64_t>(desc.DedicatedVideoMemory);
    }

    int32_t skiko_winui_getLastErrorMessage(char *buffer, int32_t bufferSize) {
#ifdef SKIKO_WINUI_MINGW
        int32_t requiredSize = static_cast<int32_t>(strlen(lastErrorMessage));
        if (buffer != nullptr && bufferSize > 0) {
            snprintf(buffer, static_cast<size_t>(bufferSize), "%s", lastErrorMessage);
            buffer[bufferSize - 1] = '\0';
        }
        return requiredSize;
#else
        if (buffer != nullptr && bufferSize > 0) {
            buffer[0] = '\0';
        }
        return 0;
#endif
    }

    void skiko_winui_throwRenderExceptionForSmoke(const char *) {
    }
}

#endif
