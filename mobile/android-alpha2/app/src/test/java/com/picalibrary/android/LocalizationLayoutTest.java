package com.picalibrary.android;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * Non-artifact multilingual layout gate. It exercises the real programmatic Android UI
 * at three representative widths and verifies horizontal bounds, single-line clipping,
 * and ordinary 44dp touch targets.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class LocalizationLayoutTest {
    @Test public void compactShelfIsOnlyForShortWideWindows(){
        assertTrue(UnifiedComicCollectionAdapter.sideBySide(3,750,375));
        assertTrue(UnifiedComicCollectionAdapter.sideBySide(2,640,360));
        assertFalse(UnifiedComicCollectionAdapter.sideBySide(5,750,375));
        assertFalse(UnifiedComicCollectionAdapter.sideBySide(3,375,750));
        assertFalse(UnifiedComicCollectionAdapter.sideBySide(3,1024,768));
        assertTrue(UnifiedComicCollectionAdapter.sideBySide(0,375,750));
    }
    private static final int HEIGHT_DP = 900;

    @Test public void titleCoverHandlesSmallSizesAndLongNames(){
        android.graphics.Bitmap surface=android.graphics.Bitmap.createBitmap(92,140,android.graphics.Bitmap.Config.ARGB_8888);
        for(String name:new String[]{null,"","云上花园","The long road to a new home 12345678901234567890","青い空と静かな森 🌿"}){
            TitleCoverDrawable cover=new TitleCoverDrawable(name,"t");
            cover.setBounds(0,0,92,140);
            cover.draw(new android.graphics.Canvas(surface));
        }
    }

    @Test public void staleCoverCannotOverwriteEvenSameBookRebound(){
        android.widget.ImageView view=new android.widget.ImageView(RuntimeEnvironment.getApplication());
        TitleCoverDrawable first=new TitleCoverDrawable("Book","id");
        TitleCoverDrawable second=new TitleCoverDrawable("Book","id");
        android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(8,8,android.graphics.Bitmap.Config.ARGB_8888);
        view.setImageDrawable(first);
        view.setImageDrawable(second);
        CoverRepository.applyIfCurrent(view,first,bitmap);
        assertSame(second,view.getDrawable());
        CoverRepository.applyIfCurrent(view,second,bitmap);
        assertSame(bitmap,((android.graphics.drawable.BitmapDrawable)view.getDrawable()).getBitmap());
        view.setImageDrawable(null);
        CoverRepository.applyIfCurrent(view,second,bitmap);
        assertNull(view.getDrawable());
    }

    @Test public void tourRevealsOffscreenControlsInBothDirections(){
        try(ActivityController<Activity> holder=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=holder.get();
            android.widget.ScrollView scroll=new android.widget.ScrollView(a);
            android.widget.LinearLayout rows=new android.widget.LinearLayout(a);
            rows.setOrientation(android.widget.LinearLayout.VERTICAL);
            scroll.addView(rows);
            for(int i=0;i<13;i++)rows.addView(new Button(a),320,90);
            a.setContentView(scroll);
            scroll.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(460,View.MeasureSpec.EXACTLY));
            scroll.layout(0,0,320,460);
            AndroidOnboarding.reveal(rows.getChildAt(11));
            assertTrue(scroll.getScrollY()+460>=rows.getChildAt(11).getBottom());
            AndroidOnboarding.reveal(rows.getChildAt(0));
            assertEquals(0,scroll.getScrollY());
        }
    }

    @Test public void deferredTourSurvivesRestartButDoesNotMarkTourComplete(){
        Context app=RuntimeEnvironment.getApplication();
        android.content.SharedPreferences prefs=app.getSharedPreferences("pica-onboarding-v1",0);
        prefs.edit().clear().commit();
        assertTrue(OnboardingStore.shouldPrompt(app));
        OnboardingStore.later(app);
        long at=prefs.getLong("laterAt-"+OnboardingStore.CURRENT_VERSION,-1);
        assertTrue(at>0);
        assertFalse(OnboardingStore.shouldPrompt(app,at+OnboardingStore.WEEK-1));
        assertTrue(OnboardingStore.shouldPrompt(app,at+OnboardingStore.WEEK));
        assertTrue(OnboardingStore.shouldPrompt(app,at-1));
        assertEquals(0,OnboardingStore.completedVersion(app));
        OnboardingStore.neverAuto(app);
        assertFalse(OnboardingStore.shouldPrompt(app,at+2*OnboardingStore.WEEK));
    }

    @Test @Config(qualifiers = "w360dp-h900dp-mdpi")
    public void zhCn360() { runScenario(LocaleStore.ZH_CN, 360); }

    @Test @Config(qualifiers = "w360dp-h900dp-mdpi")
    public void ja360() { runScenario(LocaleStore.JA, 360); }

    @Test @Config(qualifiers = "w360dp-h900dp-mdpi")
    public void en360() { runScenario(LocaleStore.EN, 360); }

    @Test @Config(qualifiers = "w412dp-h900dp-mdpi")
    public void zhCn412() { runScenario(LocaleStore.ZH_CN, 412); }

    @Test @Config(qualifiers = "w412dp-h900dp-mdpi")
    public void ja412() { runScenario(LocaleStore.JA, 412); }

    @Test @Config(qualifiers = "w412dp-h900dp-mdpi")
    public void en412() { runScenario(LocaleStore.EN, 412); }

    @Test @Config(qualifiers = "w600dp-h900dp-mdpi")
    public void zhCn600() { runScenario(LocaleStore.ZH_CN, 600); }

    @Test @Config(qualifiers = "w600dp-h900dp-mdpi")
    public void ja600() { runScenario(LocaleStore.JA, 600); }

    @Test @Config(qualifiers = "w600dp-h900dp-mdpi")
    public void en600() { runScenario(LocaleStore.EN, 600); }

    @Test public void searchStartsAtTopAndClearRestoresLibraryOffset() throws Exception {
        Context app=RuntimeEnvironment.getApplication();
        OnboardingStore.setAutoShow(app,false);
        app.getSharedPreferences("alpha81-ui",0).edit().putBoolean("libraryRefreshed",true).commit();
        try(ActivityController<HomeActivity> controller=Robolectric.buildActivity(HomeActivity.class).setup()){
            HomeActivity home=controller.get();
            int[] positions=(int[])DetailPagingUiTest.get(home,"tabListPosition");
            int[] offsets=(int[])DetailPagingUiTest.get(home,"tabListOffset");
            positions[0]=37;offsets[0]=-23;
            android.widget.EditText field=home.getWindow().getDecorView().findViewWithTag("library-search");
            Object list=DetailPagingUiTest.get(home,"activeList");
            Object pool=DetailPagingUiTest.get(home,"searchPool");
            field.setText("abc");
            assertEquals("abc",DetailPagingUiTest.get(home,"libraryQuery"));
            assertEquals(0,positions[0]);assertEquals(0,offsets[0]);
            field.setText("xyz");
            assertEquals("xyz",DetailPagingUiTest.get(home,"libraryQuery"));
            home.onBackPressed();
            assertFalse(home.isFinishing());
            assertEquals("",field.getText().toString());
            assertSame(field,home.getWindow().getDecorView().findViewWithTag("library-search"));
            assertSame(list,DetailPagingUiTest.get(home,"activeList"));
            assertSame(pool,DetailPagingUiTest.get(home,"searchPool"));
            assertEquals(37,positions[0]);assertEquals(-23,offsets[0]);
        }
    }

    private void runScenario(String language, int widthDp) {
        Context app = RuntimeEnvironment.getApplication();
        LocaleStore.set(app, language);
        OnboardingStore.setAutoShow(app, false);
        app.getSharedPreferences("pica-disclaimer-v1", Context.MODE_PRIVATE)
                .edit().putString("accepted_version", "1").commit();
        app.getSharedPreferences("alpha81-ui", Context.MODE_PRIVATE)
                .edit().putBoolean("libraryRefreshed", true).commit();

        for (int tab = 0; tab < 4; tab++) {
            Intent intent = new Intent(app, HomeActivity.class).putExtra("tab", tab);
            checkActivity(HomeActivity.class, intent, widthDp, language + "/home-tab-" + tab);
        }

        checkActivity(RecommendationStyleActivity.class, new Intent(app, RecommendationStyleActivity.class),
                widthDp, language + "/recommendation-settings");
        checkActivity(PairingActivity.class, new Intent(app, PairingActivity.class),
                widthDp, language + "/pairing");
        checkActivity(OnboardingSettingsActivity.class, new Intent(app, OnboardingSettingsActivity.class),
                widthDp, language + "/onboarding-settings");
        checkActivity(StorageHubActivity.class,new Intent(app,StorageHubActivity.class),widthDp,language+"/storage");
        checkActivity(DownloadsActivity.class,new Intent(app,DownloadsActivity.class),widthDp,language+"/downloads");
        checkActivity(HistoryActivity.class,new Intent(app,HistoryActivity.class),widthDp,language+"/history");
        checkActivity(AuthorWorksActivity.class,new Intent(app,AuthorWorksActivity.class)
                .putExtra("authorName","Long artist name · 長い名前 · 非常长的作者名称"),widthDp,language+"/author");
        checkActivity(PicaBrowseActivity.class,new Intent(app,PicaBrowseActivity.class)
                .putExtra("sourceMode","jm"),widthDp,language+"/online-passive");
    }

    private <T extends Activity> void checkActivity(
            Class<T> cls, Intent intent, int widthDp, String label) {
        ActivityController<T> controller = Robolectric.buildActivity(cls, intent)
                .create().start().resume().visible();
        try {
            T activity = controller.get();
            ViewGroup content = activity.findViewById(android.R.id.content);
            assertNotNull(label + ": content view missing", content);
            if(label.endsWith("/online-passive")){
                String hint=LocalizedText.ui(activity,"搜索 JM","Search JM","JM を検索");
                String status=LocalizedText.ui(activity,"不参与推荐","Excluded from recommendations","おすすめ対象外");
                assertTrue(label+": search hint",containsLabel(content,hint));
                assertTrue(label+": welcome",containsLabel(content,status));
            }
            if(label.endsWith("/home-tab-2")){
                assertTrue(label+": nav",containsLabel(content,LocalizedText.ui(activity,"推荐","For you","おすすめ")));
                assertTrue(label+": JM row",containsLabel(content,LocalizedText.ui(activity,"JM（测试）","JM (test)","JM（テスト）")));
            }

            int width = widthDp;
            int height = HEIGHT_DP;
            int widthSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY);
            int heightSpec = View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY);
            content.measure(widthSpec, heightSpec);
            content.layout(0, 0, width, height);
            if(label.endsWith("/home-tab-0")){
                TextView heading=content.findViewWithTag("library-heading");
                assertNotNull(label,heading);
                assertEquals(label,1,heading.getLineCount());
                View menu=content.findViewWithTag(AndroidOnboarding.LIBRARY_REFRESH);
                assertNotNull(label,menu);
                menu.performClick();
                android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
                assertTrue(label,dialog.isShowing());
                View options=dialog.getWindow().getDecorView();
                assertTrue(label,containsLabel(options,LocalizedText.ui(activity,"显示","View","表示")));
                assertTrue(label,containsLabel(options,LocalizedText.ui(activity,"刷新书库","Refresh library","ライブラリを更新")));
                dialog.dismiss();
            }else if(label.endsWith("/home-tab-1")){
                View pair=content.findViewWithTag(AndroidOnboarding.RECOMMEND_BUILD);
                View account=content.findViewWithTag("recommend-pica-setup");
                assertNotNull(label,pair);
                assertNotNull(label,account);
                pair.performClick();
                assertEquals(PairingActivity.class.getName(),org.robolectric.Shadows.shadowOf(activity).getNextStartedActivity().getComponent().getClassName());
                account.performClick();
                assertEquals(PicaAccountActivity.class.getName(),org.robolectric.Shadows.shadowOf(activity).getNextStartedActivity().getComponent().getClassName());
            }

            List<String> problems = new ArrayList<>();
            inspect(content, content, width, problems);
            assertTrue(label + "\n" + String.join("\n", problems), problems.isEmpty());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    private boolean containsLabel(View item,String part){
        if(item.getVisibility()!=View.VISIBLE)return false;
        if(item instanceof TextView){
            TextView text=(TextView)item;
            if(text.getText().toString().contains(part)||String.valueOf(text.getHint()).contains(part))return true;
        }
        if(item instanceof ViewGroup){
            ViewGroup group=(ViewGroup)item;
            for(int i=0;i<group.getChildCount();i++)if(containsLabel(group.getChildAt(i),part))return true;
        }
        return false;
    }
    private void inspect(ViewGroup root, View view, int width, List<String> problems) {
        if (view.getVisibility() != View.VISIBLE || view.getWidth() <= 0 || view.getHeight() <= 0) return;

        if (view != root && !insideHorizontalScroller(view, root)) {
            Rect rect = new Rect();
            view.getDrawingRect(rect);
            try {
                root.offsetDescendantRectToMyCoords(view, rect);
                if (rect.left < -2 || rect.right > width + 2) {
                    problems.add("horizontal overflow: " + describe(view) + " rect=" + rect + " rootWidth=" + width);
                }
            } catch (IllegalArgumentException ignored) {
                // The view was detached by a synchronous Activity refresh; it is not part of the final surface.
            }
        }

        if ((view instanceof Button || view instanceof ImageButton) && view.isClickable()) {
            String text = view instanceof TextView ? String.valueOf(((TextView) view).getText()) : "";
            boolean delegatedInfoTip = "!".equals(text);
            if (!delegatedInfoTip && view.getHeight() < 44) {
                problems.add("touch target <44dp: " + describe(view) + " height=" + view.getHeight());
            }
        }

        if (view instanceof TextView && !(view instanceof EditText)) {
            TextView tv = (TextView) view;
            Layout layout = tv.getLayout();
            int available = Math.max(0, tv.getWidth() - tv.getPaddingLeft() - tv.getPaddingRight());
            if (layout != null && tv.getMaxLines() == 1 && tv.getEllipsize() == null && layout.getLineCount() > 0) {
                float lineWidth = layout.getLineWidth(0);
                if (lineWidth > available + 2) {
                    problems.add("single-line text clipped: " + describe(tv) +
                            " textWidth=" + Math.round(lineWidth) + " available=" + available);
                }
            }
        }

        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                inspect(root, group.getChildAt(i), width, problems);
            }
        }
    }

    private boolean insideHorizontalScroller(View view, View root) {
        android.view.ViewParent parent = view.getParent();
        while (parent instanceof View && parent != root) {
            if (parent instanceof HorizontalScrollView) return true;
            parent = parent.getParent();
        }
        return false;
    }

    private String describe(View view) {
        String type = view.getClass().getSimpleName();
        if (view instanceof TextView) {
            String text = String.valueOf(((TextView) view).getText()).replaceAll("\\s+", " ").trim();
            if (text.length() > 80) text = text.substring(0, 80) + "…";
            return type + "(\"" + text + "\")";
        }
        CharSequence description = view.getContentDescription();
        return description == null ? type : type + "(" + description + ")";
    }
}
