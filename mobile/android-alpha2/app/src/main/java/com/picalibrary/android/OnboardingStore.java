package com.picalibrary.android;

import android.content.Context;
import android.content.SharedPreferences;

/** Automatic reminders are deferred across restarts. Manual replay bypasses this gate. */
final class OnboardingStore {
    static final int CURRENT_VERSION=2;
    private static final String PREFS="pica-onboarding-v1";
    private static final String COMPLETED="completedVersion";
    private static final String DISMISSED="dismissedVersion";
    private static final String AUTO="autoShow";
    private static final String DEFERRED="laterAt-"+CURRENT_VERSION;
    static final long WEEK=7L*24*60*60*1000;

    private OnboardingStore(){}

    static boolean autoShow(Context c){return c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getBoolean(AUTO,true);}
    static void setAutoShow(Context c,boolean value){c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putBoolean(AUTO,value).apply();}
    static int completedVersion(Context c){return c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getInt(COMPLETED,0);}
    static int dismissedVersion(Context c){return c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getInt(DISMISSED,0);}

    static boolean shouldPrompt(Context c){
        return shouldPrompt(c,System.currentTimeMillis());
    }
    static boolean shouldPrompt(Context c,long now){
        if(!autoShow(c)||Math.max(completedVersion(c),dismissedVersion(c))>=CURRENT_VERSION)return false;
        long at=c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getLong(DEFERRED,-1);
        return at<0||now<at||now-at>=WEEK;
    }
    static void later(Context c){
        c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putLong(DEFERRED,System.currentTimeMillis()).apply();
    }
    static void skip(Context c){c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putInt(DISMISSED,CURRENT_VERSION).apply();}
    static void complete(Context c){c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putInt(COMPLETED,CURRENT_VERSION).putInt(DISMISSED,0).apply();}
    static void neverAuto(Context c){c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putBoolean(AUTO,false).putInt(DISMISSED,CURRENT_VERSION).apply();}
}
