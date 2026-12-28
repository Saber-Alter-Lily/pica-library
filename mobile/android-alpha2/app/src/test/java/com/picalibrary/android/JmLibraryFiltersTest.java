package com.picalibrary.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="zh-rCN")
public class JmLibraryFiltersTest {
    private static Button find(View v,String prefix){
        if(v instanceof Button&&((Button)v).getText().toString().startsWith(prefix))return (Button)v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                Button hit=find(group.getChildAt(i),prefix);
                if(hit!=null)return hit;
            }
        }
        return null;
    }
    private static Button find(AlertDialog dialog,String prefix){
        return find(dialog.getWindow().getDecorView(),prefix);
    }
    private static AlertDialog advanced(AlertDialog main){
        assertTrue(find(main,"更多筛选").performClick());
        AlertDialog advanced=ShadowAlertDialog.getLatestAlertDialog();
        assertNotSame(main,advanced);
        return advanced;
    }
    private static void apply(AlertDialog main,AlertDialog advanced){
        assertTrue(advanced.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(main.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
        shadowOf(Looper.getMainLooper()).idle();
    }
    @Test public void jmOnlineRequiresExplicitBindingAndDoesNotMatchOtherProviders(){
        try(var ctrl=Robolectric.buildActivity(Activity.class).setup()){
            UnifiedCatalogStore.Entry online=new UnifiedCatalogStore.Entry("jm:17");
            online.providerId="jm";online.sourceBindings.add("jm");
            UnifiedCatalogStore.Entry offline=new UnifiedCatalogStore.Entry("jm:18");
            offline.phoneDownloaded=true;
            UnifiedCatalogStore.Entry bound=new UnifiedCatalogStore.Entry("local-copy");
            bound.sourceBindings.add("jm");
            UnifiedCatalogStore.Entry pica=new UnifiedCatalogStore.Entry("other");
            pica.picaAvailable=true;
            List<UnifiedCatalogStore.Entry> books=Arrays.asList(offline,online,bound,pica);
            AtomicReference<UnifiedLibraryFilter.Spec> applied=new AtomicReference<>();
            UnifiedLibraryFilterDialog.show(ctrl.get(),new UnifiedLibraryFilter.Spec(),
                    UnifiedLibraryFilter.facets(books),applied::set);
            AlertDialog main=ShadowAlertDialog.getLatestAlertDialog(),extra=advanced(main);
            assertNull(find(extra,"前往 JM"));
            find(extra,"JM").performClick();
            find(extra,"在线可读").performClick();
            apply(main,extra);
            assertEquals(Collections.singleton(UnifiedLibraryFilter.Provider.JM),applied.get().providers);
            assertEquals(Collections.singleton(UnifiedLibraryFilter.Location.ONLINE),applied.get().locations);
            assertEquals(new HashSet<>(Arrays.asList(online,bound)),
                    new HashSet<>(UnifiedLibraryFilter.apply(books,applied.get())));
        }
    }
    @Test public void noLocalJmOffersWelcomeOnlyAndDoesNotApplyDraft(){
        try(var ctrl=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=ctrl.get();
            UnifiedLibraryFilter.Spec original=new UnifiedLibraryFilter.Spec();
            original.text="not-for-online-search";
            original.providers.add(UnifiedLibraryFilter.Provider.PICA);
            UnifiedLibraryFilterDialog.show(a,original,
                    UnifiedLibraryFilter.facets(Collections.singletonList(new UnifiedCatalogStore.Entry("pica"))),
                    ignored->fail("Browsing must not apply the draft"));
            AlertDialog extra=advanced(ShadowAlertDialog.getLatestAlertDialog());
            assertNull(find(extra,"JM"));
            find(extra,"Pica").performClick();
            assertTrue(find(extra,"前往 JM 在线浏览").performClick());
            Intent intent=shadowOf(a).getNextStartedActivity();
            assertEquals(PicaBrowseActivity.class.getName(),intent.getComponent().getClassName());
            assertEquals(Collections.singleton("sourceMode"),intent.getExtras().keySet());
            assertEquals("jm",intent.getStringExtra("sourceMode"));
            assertNull(intent.getData());
            assertEquals(Collections.singleton(UnifiedLibraryFilter.Provider.PICA),original.providers);
        }
    }
    @Test public void staleJmRuleIsRemovableWithoutChangingOtherPreferences(){
        try(var ctrl=Robolectric.buildActivity(Activity.class).setup()){
            UnifiedLibraryFilter.Spec old=new UnifiedLibraryFilter.Spec();
            old.providers.addAll(Arrays.asList(UnifiedLibraryFilter.Provider.JM,UnifiedLibraryFilter.Provider.EH));
            old.sort=UnifiedLibraryFilter.Sort.AUTHOR;
            AtomicReference<UnifiedLibraryFilter.Spec> applied=new AtomicReference<>();
            UnifiedLibraryFilterDialog.show(ctrl.get(),old,
                    UnifiedLibraryFilter.facets(Collections.emptyList()),applied::set);
            AlertDialog main=ShadowAlertDialog.getLatestAlertDialog(),extra=advanced(main);
            CheckBox jm=(CheckBox)find(extra,"JM");
            assertTrue(jm.isChecked());
            assertTrue(jm.isEnabled());
            jm.performClick();
            assertFalse(jm.isChecked());
            assertFalse(jm.isEnabled());
            assertTrue(old.providers.contains(UnifiedLibraryFilter.Provider.JM));
            assertNull(applied.get());
            apply(main,extra);
            assertEquals(Collections.singleton(UnifiedLibraryFilter.Provider.EH),applied.get().providers);
            assertEquals(UnifiedLibraryFilter.Sort.AUTHOR,applied.get().sort);
        }
    }
}
