package com.picalibrary.android;

import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import io.github.jukomu.jmcomic.api.enums.OrderBy;
import io.github.jukomu.jmcomic.api.enums.TimeOption;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;

/** Explicit opt-in. No credentials, screen, files, body pages or content log. Never runs in CI. */
@RunWith(AndroidJUnit4.class)
public final class JmAnonymousMetadataTest {
    @Test public void publicRankingAndOneAlbum(){
        Assume.assumeTrue("com.picalibrary.android.jmqa".equals(InstrumentationRegistry.getInstrumentation()
            .getTargetContext().getPackageName()));
        Assume.assumeTrue("yes".equals(InstrumentationRegistry.getArguments().getString("qaPublicMetadata")));
        long start=SystemClock.elapsedRealtime();
        String stage="rank";
        JmNative.close();
        try {
            long epoch=JmNative.epoch();
            JmNative.Page page=JmNative.browse("",1,false,JmDiscovery.ranked(OrderBy.MOST_LIKED,TimeOption.WEEK,"QA"));
            int count=page.ids.size(),known=0,covers=0,declared=0;
            if(count<1)throw new IllegalStateException();
            for(String id:page.ids){
                if(JmNative.tagsKnown(id))known++;
                String url=JmNative.cover(id,epoch);
                if(!url.isEmpty())declared++;
                if(JmCover.accepts(id,url))covers++;
            }
            stage="detail rows="+count+" tags="+known+" supplied="+declared+" accepted="+covers;
            String id=page.ids.get(0);
            JmNative.details(id,epoch);
            stage="map "+stage;
            CrossSourceTags grouped=new CrossSourceTags(MobileTagRegistry.load(InstrumentationRegistry.getInstrumentation().getTargetContext()));
            boolean found=JmNative.indexTags(grouped,id,epoch);
            int terms=JmNative.lookupTerms(id,false,epoch).size();
            int chapters=JmNative.source(epoch).episodes(id).size();
            boolean check="yes".equals(InstrumentationRegistry.getArguments().getString("qaCoverHeaders"));
            if(check){
                if(covers!=count||!JmCover.accepts(id,JmNative.cover(id,epoch)))throw new IllegalStateException();
                // No user agent credentials, cookies, redirection or body request.
                okhttp3.OkHttpClient transport=new okhttp3.OkHttpClient.Builder().followRedirects(false)
                        .followSslRedirects(false).retryOnConnectionFailure(false)
                        .callTimeout(9,java.util.concurrent.TimeUnit.SECONDS).build();
                okhttp3.Request request=new okhttp3.Request.Builder().url(JmNative.cover(id,epoch)).head().build();
                try(okhttp3.Response response=transport.newCall(request).execute()){
                    String type=response.header("Content-Type","");
                    stage+=" head="+response.code()+" imageType="+type.startsWith("image/");
                    if(response.code()!=200||!type.startsWith("image/"))throw new IllegalStateException();
                }
            }
            if("yes".equals(InstrumentationRegistry.getArguments().getString("qaCoverMemory"))){
                java.util.concurrent.atomic.AtomicInteger calls=new java.util.concurrent.atomic.AtomicInteger();
                java.lang.reflect.Method download=JmCover.class.getDeclaredMethod("download",String.class);
                download.setAccessible(true);
                JmCover.ByteFetch onlyOne=url->{
                    if(calls.incrementAndGet()!=1)throw new java.io.IOException("More than one request");
                    try{return (byte[])download.invoke(null,url);}
                    catch(Exception failure){throw new java.io.IOException("No jacket");}
                };
                android.graphics.Bitmap image=JmCover.requestBytes(id,epoch,onlyOne)
                        .get(12,java.util.concurrent.TimeUnit.SECONDS);
                if(image==null||image.getWidth()<1||image.getHeight()<1)throw new IllegalStateException();
                boolean same=image==JmCover.requestBytes(id,epoch,onlyOne)
                        .get(2,java.util.concurrent.TimeUnit.SECONDS);
                stage+=" decoded=true reused="+same+" requestCount="+calls.get();
                if(!same||calls.get()!=1)throw new IllegalStateException();
                JmNative.close();
                if(JmCover.requestBytes(id,epoch,onlyOne).get(2,java.util.concurrent.TimeUnit.SECONDS)!=null||
                        calls.get()!=1)throw new IllegalStateException();
                stage+=" staleSessionRejected=true";
            }
            String result=stage+" known="+found+" raw="+terms+" groups="+grouped.groups.size()+" chapters="+chapters+
                " ms="+(SystemClock.elapsedRealtime()-start);
            android.os.Bundle report=new android.os.Bundle();
            report.putString("stream","\nJM_QA "+result+"\n");
            InstrumentationRegistry.getInstrumentation().sendStatus(0,report);
            if(chapters<1||!found||terms>0&&grouped.groups.isEmpty())throw new IllegalStateException();
        }catch(Exception|LinkageError e){
            StringBuilder out=new StringBuilder("JM QA ").append(stage);
            Throwable cause=e;
            for(int i=0;i<7&&cause!=null;i++,cause=cause.getCause()){
                out.append(" ").append(cause.getClass().getSimpleName());
                if(cause.getStackTrace().length>0)out.append("@").append(cause.getStackTrace()[0].getClassName())
                    .append(":").append(cause.getStackTrace()[0].getLineNumber());
            }
            throw new AssertionError(out+" ms="+(SystemClock.elapsedRealtime()-start));
        }finally{JmNative.close();}
    }
}
