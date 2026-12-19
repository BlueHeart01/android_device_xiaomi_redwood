/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include <binder/IBinder.h>

#include <string>

#include <sys/types.h>

// Declared in a namespace named after the class, so the functions get the
// mangled names of SurfaceComposerClient's static members without pulling
// in the class itself.
namespace android {
namespace SurfaceComposerClient {

sp<IBinder> createVirtualDisplay(const std::string& displayName, bool isSecure,
                                 bool optimizeForPower, const std::string& uniqueId, uid_t ownerUid,
                                 bool includeContentFromAllUids, float requestedRefreshRate);

// android-17.0.0_r2 added includeContentFromAllUids after the owner uid.
// libwfdmmsrc_system still calls the one without it; true is the default
// the new one has.
sp<IBinder> createVirtualDisplay(const std::string& displayName, bool isSecure,
                                 bool optimizeForPower, const std::string& uniqueId, uid_t ownerUid,
                                 float requestedRefreshRate) {
    return createVirtualDisplay(displayName, isSecure, optimizeForPower, uniqueId, ownerUid, true,
                                requestedRefreshRate);
}

}  // namespace SurfaceComposerClient
}  // namespace android
