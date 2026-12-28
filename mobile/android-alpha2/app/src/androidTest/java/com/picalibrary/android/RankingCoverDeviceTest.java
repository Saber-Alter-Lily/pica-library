package com.picalibrary.android;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.SystemClock;
import android.view.View;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import io.github.jukomu.jmcomic.core.constant.JmConstants;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.picalibrary.sources.JmSource;
import static org.junit.Assert.*;

/** Real Android attach / visibility / hardware rendering. No remote source calls. */
@RunWith(AndroidJUnit4.class)
public class RankingCoverDeviceTest {
    private final ImageView[] cards=new ImageView[3];
    private final AtomicIntegerArray calls=new AtomicIntegerArray(3);
    private final AtomicBoolean recovered=new AtomicBoolean();
    private ScrollView viewport;
    private Bitmap reply(int i){
        calls.incrementAndGet(i);
        if(!recovered.get())return null;
        Bitmap b=Bitmap.createBitmap(40,60,Bitmap.Config.ARGB_8888);
        b.eraseColor(0xff335500+i*40);
        return b;
    }
    private void waitCalls(int n){
        long end=SystemClock.uptimeMillis()+6500;
        while(SystemClock.uptimeMillis()<end){
            if(calls.get(0)>=n&&calls.get(1)>=n&&calls.get(2)>=n)break;
            SystemClock.sleep(55);
        }
        SystemClock.sleep(250);
        assertEquals("["+n+", "+n+", "+n+"]",calls.toString());
    }
    @Test public void exhaustedCardsRecoverOnReturn()throws Exception{
        android.content.Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Assume.assumeTrue("com.picalibrary.android.jmqa".equals(c.getPackageName()));
        Intent intent=new Intent(c,PicaBrowseActivity.class).putExtra("sourceMode","jm")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        JmNative.close();
        Map<String,Object> row=new HashMap<>();
        row.put("comicId","jm:27");row.put("providerId","jm");
        row.put("coverUrl","https://"+JmConstants.DEFAULT_IMAGE_DOMAINS.get(0)+"/media/albums/27.jpg");
        Method save=JmNative.class.getDeclaredMethod("retain",JmSource.class,Map.class);
        save.setAccessible(true);save.invoke(null,JmNative.source(),row);
        Field f=PicaBrowseActivity.class.getDeclaredField("viewport");f.setAccessible(true);
        try(ActivityScenario<PicaBrowseActivity> screen=ActivityScenario.launch(intent)){
            screen.onActivity(a->{
                try{viewport=(ScrollView)f.get(a);}catch(Exception e){throw new AssertionError(e);}
                LinearLayout results=(LinearLayout)viewport.getChildAt(0);
                results.removeAllViews();
                LinearLayout strip=new LinearLayout(a);
                results.addView(strip,new LinearLayout.LayoutParams(-1,Ui.dp(a,105)));
                results.addView(new View(a),new LinearLayout.LayoutParams(-1,Ui.dp(a,1600)));
                String[] ids={"test","eh:24","jm:27"};
                for(int j=0;j<3;j++){
                    final int i=j;
                    String id=ids[i];
                    ImageView card=cards[i]=new ImageView(a);
                    strip.addView(card,new LinearLayout.LayoutParams(0,-1,1));
                    TitleCoverDrawable cover=new TitleCoverDrawable("QA",id);
                    card.setImageDrawable(cover);
                    if(i==2)JmCover.bind(a,card,cover,id,url->reply(i));
                    else CoverRepository.bindCard(a,card,cover,new UnifiedCatalogStore.Entry(id,"QA",""),
                        (ctx,e)->CompletableFuture.completedFuture(reply(i)));
                }
                viewport.scrollTo(0,0);
            });
            waitCalls(3);
            recovered.set(true);
            screen.onActivity(a->viewport.invalidate());
            SystemClock.sleep(450);waitCalls(3);
            screen.onActivity(a->viewport.scrollTo(0,Ui.dp(a,650)));
            SystemClock.sleep(300);
            screen.onActivity(a->{for(ImageView v:cards)assertFalse(TitleCoverDrawable.visible(v));viewport.scrollTo(0,0);});
            waitCalls(4);
            screen.onActivity(a->{
                for(int i=0;i<cards.length;i++){
                    assertTrue(cards[i].getDrawable() instanceof BitmapDrawable);
                    assertEquals(0xff335500+i*40,((BitmapDrawable)cards[i].getDrawable()).getBitmap().getPixel(0,0));
                }
            });
        }finally{JmNative.close();}
    }
}
