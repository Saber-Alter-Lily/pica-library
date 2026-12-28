package com.picalibrary.android;

import android.content.Context;
import android.widget.EditText;

/** Reader-only colors. Never rewrite the process-wide library palette for an overlay. */
final class ReaderMenu {
    final int surface,text,muted,accent,soft,bg,action,error;
    final boolean override;
    static boolean enabled(Context c){
        return c instanceof ReaderActivity && c.getSharedPreferences("reader-paper-local",0).getBoolean("darkMenus",false);
    }
    static ReaderMenu of(Context c){
        if(!(c instanceof ReaderActivity))return new ReaderMenu(c,false);
        ReaderActivity reader=(ReaderActivity)c;
        if(reader.menuPalette==null)reader.menuPalette=new ReaderMenu(c,enabled(c));
        return reader.menuPalette;
    }
    ReaderMenu(Context c,boolean enabled){
        override=enabled&&!Ui.dark();
        if(!override){
            surface=Ui.SURFACE;text=Ui.TEXT;muted=Ui.MUTED;accent=Ui.PRIMARY;
            soft=Ui.PRIMARY_SOFT;bg=Ui.BG;action=Ui.ACTION;error=Ui.BAD;
            return;
        }
        if(MashTheme.active(c)){
            surface=0xff23233a;text=0xfff7f2ff;muted=0xffc4bdd7;bg=0xff151525;action=0xff32304b;
            accent=0xffe5c3f7;soft=0xff463556;error=0xffffb4ab;
            return;
        }
        int tone=TideTheme.active(c)?TideTheme.choice(c):0;
        TideTheme.Base base=TideTheme.colors(tone==0?0:TideTheme.base(c),true);
        surface=base.surface;text=base.text;muted=base.muted;bg=base.bg;action=base.action;
        accent=tone==0?0xffd0bcff:TideTheme.ink(tone,true);
        soft=tone==0?0xff41395c:TideTheme.shade(tone,true);
        error=0xffffb4ab;
    }
    static void field(EditText e,Context c){
        Ui.styleField(e,c);
        ReaderMenu m=of(c);
        if(!m.override)return;
        e.setTextColor(m.text);e.setHintTextColor(m.muted);
        int r=Math.min(12,ThemePackStore.cardRadiusDp(c));
        android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused},Ui.outlined(m.surface,m.accent,r,c));
        bg.addState(new int[]{},Ui.outlined(m.surface,m.muted,r,c));
        e.setBackground(bg);
    }
}
