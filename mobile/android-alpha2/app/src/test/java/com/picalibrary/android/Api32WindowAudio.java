package com.picalibrary.android;

import android.media.AudioManager;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAudioManager;

/**
 * API 32 ViewRootImpl queries navigation sounds while attaching a window.
 * The Robolectric audio binder proxy on JDK 17 resolves BluetoothAddress,
 * absent in the 12L framework. Only stub this unrelated audio preference.
 */
@Implements(value=AudioManager.class, minSdk=32, maxSdk=32)
public class Api32WindowAudio extends ShadowAudioManager {
    @Implementation protected boolean areNavigationRepeatSoundEffectsEnabled(){return false;}
}
