package com.picalibrary.android;

import android.content.Context;
import androidx.work.*;
import java.util.concurrent.TimeUnit;

final class NativeRecommendationJobs {
    static final String UNIQUE_NAME="native-recommendation-v3";
    static final String TAG="native-recommendation";
    private NativeRecommendationJobs(){}

    static final String LOCAL_ONLY="local-reservoir-only";
    static boolean offlineRound(Context c){
        if(!PortableRecommendationPackageStore.load(c).available())return false;
        android.net.ConnectivityManager manager=c.getSystemService(android.net.ConnectivityManager.class);
        if(manager==null)return true;
        android.net.Network network=manager.getActiveNetwork();
        android.net.NetworkCapabilities caps=network==null?null:manager.getNetworkCapabilities(network);
        return caps==null||!caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }
    static OneTimeWorkRequest request(boolean local){
        Constraints constraints=new Constraints.Builder().setRequiredNetworkType(
                local?NetworkType.NOT_REQUIRED:NetworkType.CONNECTED).build();
        return AndroidTaskResources.tag(
            new OneTimeWorkRequest.Builder(NativeRecommendationWorker.class),
            local?null:AndroidTaskResources.PROVIDER_NETWORK,
            AndroidTaskResources.CPU_ANALYSIS
        ).setConstraints(constraints).setInputData(new Data.Builder().putBoolean(LOCAL_ONLY,local).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS)
            .addTag(TAG).build();
    }
    private static void enqueue(Context context,ExistingWorkPolicy policy){enqueue(context,policy,request(offlineRound(context)));}
    static OneTimeWorkRequest cachedRequest(){return request(true);}
    static void refreshCached(Context context){
        acknowledgePause(context,false);
        MobileTaskPauseStore.setPaused(context,"recommendation",UNIQUE_NAME,false);
        enqueue(context,ExistingWorkPolicy.REPLACE,cachedRequest());
    }
    private static void enqueue(Context context,ExistingWorkPolicy policy,OneTimeWorkRequest request){
        WorkManager.getInstance(context.getApplicationContext()).enqueueUniqueWork(UNIQUE_NAME,policy,request);
        MobileTaskRegistryStore.setWorkId(context,"recommendation",UNIQUE_NAME,request.getId());
    }
    static void enqueue(Context context){acknowledgePause(context,false);MobileTaskPauseStore.setPaused(context,"recommendation",UNIQUE_NAME,false);enqueue(context,ExistingWorkPolicy.KEEP);}
    static void refresh(Context context){acknowledgePause(context,false);MobileTaskPauseStore.setPaused(context,"recommendation",UNIQUE_NAME,false);enqueue(context,ExistingWorkPolicy.REPLACE);}
    static void pause(Context context){MobileTaskPauseStore.putBoolean(context,"recommendation",UNIQUE_NAME,"pauseAck",false);MobileTaskPauseStore.setPaused(context,"recommendation",UNIQUE_NAME,true);}
    static void resume(Context context){MobileTaskPauseStore.putBoolean(context,"recommendation",UNIQUE_NAME,"pauseAck",false);MobileTaskPauseStore.setPaused(context,"recommendation",UNIQUE_NAME,false);enqueue(context,ExistingWorkPolicy.KEEP);}
    static void cancel(Context context){MobileTaskPauseStore.putBoolean(context,"recommendation",UNIQUE_NAME,"pauseAck",false);MobileTaskPauseStore.setPaused(context,"recommendation",UNIQUE_NAME,false);MobileTaskRegistryStore.clearWorkId(context,"recommendation",UNIQUE_NAME);WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(UNIQUE_NAME);}
    static void complete(Context context){MobileTaskRegistryStore.clearWorkId(context,"recommendation",UNIQUE_NAME);}
    static boolean paused(Context context){return MobileTaskPauseStore.isPaused(context,"recommendation",UNIQUE_NAME);}
    static boolean pauseAcknowledged(Context context){return MobileTaskPauseStore.getBoolean(context,"recommendation",UNIQUE_NAME,"pauseAck",false);}
    static void acknowledgePause(Context context,boolean value){MobileTaskPauseStore.putBoolean(context,"recommendation",UNIQUE_NAME,"pauseAck",value);}
}
