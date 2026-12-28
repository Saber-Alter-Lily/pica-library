package com.picalibrary.android;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.widget.Button;
import android.widget.LinearLayout;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="zh-rCN-w320dp-h640dp")
public class MashNavigationTest {
    private boolean hasTrack(Button button){
        if(!(button.getBackground() instanceof RippleDrawable))return false;
        RippleDrawable ripple=(RippleDrawable)button.getBackground();
        for(int layer=0;layer<ripple.getNumberOfLayers();layer++)
            if(ripple.getDrawable(layer) instanceof MashNavigationInk)return true;
        return false;
    }

    @Test public void onlySelectedTabHasInkAndRestoringThemeRemovesIt(){
        try(var screen=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=screen.get();
            Assume.assumeTrue(MashTheme.available(a));
            var prefs=a.getSharedPreferences("jm-mash-v1",0);
            prefs.edit().putBoolean("enabled",true).putBoolean("quiet",true).apply();
            try{
                for(int selected=0;selected<4;selected++){
                    LinearLayout nav=ShellNavigation.build(a,selected);
                    assertEquals(4,nav.getChildCount());
                    for(int index=0;index<4;index++){
                        Button tab=(Button)nav.getChildAt(index);
                        assertEquals(index==selected,tab.isSelected());
                        assertEquals(index==selected,hasTrack(tab));
                        assertEquals(tab.getText().toString(),tab.getContentDescription().toString());
                        assertEquals("pica-tour-nav-"+index,tab.getTag());
                        assertTrue(tab.hasOnClickListeners());
                        assertEquals(Ui.dp(a,52),tab.getMinimumHeight());
                        Drawable icon=tab.getCompoundDrawables()[1];
                        assertTrue(icon instanceof MashGlyph);
                        assertEquals(Ui.dp(a,24),icon.getBounds().height());
                    }
                }
            }finally{prefs.edit().clear().apply();}
            Button plain=(Button)ShellNavigation.build(a,0).getChildAt(0);
            assertFalse(hasTrack(plain));
            assertFalse(plain.getCompoundDrawables()[1] instanceof MashGlyph);
        }
    }
}
