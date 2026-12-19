/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include <gui/IGraphicBufferProducer.h>

#include <optional>

using android::IBinder;
using android::IGraphicBufferProducer;
using android::sp;

// android-17.0.0_r2 added an optional SurfaceConfig to the Surface
// constructor, so libgui no longer exports the one that ends at the
// surface control handle. lib-imsvideocodec and libwfdmmsrc_system still
// call it.
extern "C" void*
_ZN7android7SurfaceC1ERKNS_2spINS_22IGraphicBufferProducerEEEbRKNS1_INS_7IBinderEEENSt3__18optionalINS2_13SurfaceConfigEEE(
        void* thisptr, const sp<IGraphicBufferProducer>& bufferProducer, bool controlledByApp,
        const sp<IBinder>& surfaceControlHandle,
        std::optional<IGraphicBufferProducer::SurfaceConfig> surfaceConfig);

extern "C" void* _ZN7android7SurfaceC1ERKNS_2spINS_22IGraphicBufferProducerEEEbRKNS1_INS_7IBinderEEE(
        void* thisptr, const sp<IGraphicBufferProducer>& bufferProducer, bool controlledByApp,
        const sp<IBinder>& surfaceControlHandle) {
    return _ZN7android7SurfaceC1ERKNS_2spINS_22IGraphicBufferProducerEEEbRKNS1_INS_7IBinderEEENSt3__18optionalINS2_13SurfaceConfigEEE(
            thisptr, bufferProducer, controlledByApp, surfaceControlHandle, std::nullopt);
}
