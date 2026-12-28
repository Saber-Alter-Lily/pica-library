package com.picalibrary.android;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.work.*;

/** Builds a mobile-native Recommendation V3 cycle without depending on Desktop. */
public final class NativeRecommendationWorker extends Worker {
    static final String KEY_PHASE="phase",KEY_DONE="done",KEY_TOTAL="total";
    static final String KEY_NO_UNSEEN="noUnseen";
    private static final String CHANNEL="native-recommendation";
    private boolean pauseAnnounced;
    private volatile String lastPhase="正在准备手机推荐";
    private volatile int lastDone,lastTotal;
    public NativeRecommendationWorker(@NonNull Context context,@NonNull WorkerParameters params){super(context,params);}

    @NonNull @Override public Result doWork(){
        try{
            setForegroundAsync(foreground("正在准备手机推荐",0,0));
            NativeRecommendationStore.Snapshot snapshot=NativeRecommendationEngine.build(getApplicationContext(),(phase,done,total)->{
                lastPhase=phase;lastDone=done;lastTotal=total;
                Data data=new Data.Builder().putString(KEY_PHASE,phase).putInt(KEY_DONE,done).putInt(KEY_TOTAL,total).build();setProgressAsync(data);setForegroundAsync(foreground(phase,done,total));
            },this::checkpoint,getInputData().getBoolean(NativeRecommendationJobs.LOCAL_ONLY,false));
            if(!snapshot.available()&&NativeRecommendationPolicy.readinessRank(snapshot.candidateCount)==0){
                return Result.failure(new Data.Builder().putString(KEY_PHASE,"候选池不足："+snapshot.candidateCount+" 本").putInt(KEY_DONE,snapshot.candidateCount).putInt(KEY_TOTAL,NativeRecommendationPolicy.TARGET_POOL).build());
            }
            NativeRecommendationJobs.complete(getApplicationContext());
            return Result.success(new Data.Builder().putString(KEY_PHASE,"手机原生 Recommendation V3 已更新").putInt(KEY_DONE,snapshot.batches.size()).putInt(KEY_TOTAL,NativeRecommendationPolicy.MAX_BATCHES).build());
        }catch(NativeRecommendationEngine.NoUnseenWorks empty){
            // This is a legitimate shortage, not a transient network exception or a new round.
            NativeRecommendationJobs.complete(getApplicationContext());
            String message=LocalizedText.ui(getApplicationContext(),"暂无新作品，当前推荐不变。",
                    "No new matches. Recommendations unchanged.","新しい候補がないため、現在のおすすめを維持します。");
            return Result.success(new Data.Builder().putBoolean(KEY_NO_UNSEEN,true).putString(KEY_PHASE,message).build());
        }catch(Exception e){
            String message=e.getMessage()==null?"手机推荐生成失败":e.getMessage();
            if(isStopped())return Result.failure(new Data.Builder().putString(KEY_PHASE,NativeRecommendationJobs.paused(getApplicationContext())?"推荐生成已暂停":"推荐生成已取消").build());
            if(getRunAttemptCount()<2)return Result.retry();
            return Result.failure(new Data.Builder().putString(KEY_PHASE,message).build());
        }
    }

    private void checkpoint() throws Exception {
        Context app=getApplicationContext();
        while(NativeRecommendationJobs.paused(app)){
            if(isStopped())throw new InterruptedException("推荐任务已取消");
            if(!pauseAnnounced){
                pauseAnnounced=true;NativeRecommendationJobs.acknowledgePause(app,true);
                Data data=new Data.Builder().putString(KEY_PHASE,"推荐生成已暂停 · "+lastPhase).putInt(KEY_DONE,lastDone).putInt(KEY_TOTAL,lastTotal).build();
                setProgressAsync(data);setForegroundAsync(foreground("推荐生成已暂停 · "+lastPhase,lastDone,lastTotal));
            }
            Thread.sleep(250L);
        }
        pauseAnnounced=false;NativeRecommendationJobs.acknowledgePause(app,false);
        if(isStopped())throw new InterruptedException("推荐任务已取消");
    }

    private ForegroundInfo foreground(String text,int done,int total){
        NotificationManager manager=(NotificationManager)getApplicationContext().getSystemService(Context.NOTIFICATION_SERVICE);
        if(Build.VERSION.SDK_INT>=26)manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Pica Library 手机推荐",NotificationManager.IMPORTANCE_LOW));
        Intent intent=new Intent(getApplicationContext(),HomeActivity.class);intent.putExtra("tab",1);
        PendingIntent pending=PendingIntent.getActivity(getApplicationContext(),0x5531,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b=new NotificationCompat.Builder(getApplicationContext(),CHANNEL).setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("手机原生 Recommendation V3").setContentText(text).setContentIntent(pending).setOnlyAlertOnce(true).setOngoing(true);
        if(total>0)b.setProgress(total,Math.max(0,Math.min(done,total)),false);else b.setProgress(0,0,true);
        Notification notification=b.build();
        if(Build.VERSION.SDK_INT>=29)return new ForegroundInfo(0x55310001,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        return new ForegroundInfo(0x55310001,notification);
    }
}
