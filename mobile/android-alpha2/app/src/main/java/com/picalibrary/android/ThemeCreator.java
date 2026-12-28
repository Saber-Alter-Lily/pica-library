package com.picalibrary.android;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

/** Local documents only. Checking a file never installs, syncs or activates it. */
final class ThemeCreator {
    private static final int SAVE=6190,CHECK=6191;
    private final ThemePackActivity a;
    private String brief;
    private boolean busy;
    ThemeCreator(ThemePackActivity a){this.a=a;}
    private String t(String z,String e,String j){return LocalizedText.ui(a,z,e,j);}
    void rows(LinearLayout p){
        p.addView(SettingsRow.row(a,t("制作自己的装扮","Create a theme","テーマを作る"),"ZIP",v->compose()));
        p.addView(SettingsRow.row(a,t("检查装扮包","Check a pack","テーマを確認"),".pica-theme",v->{
            if(!busy)a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),CHECK);
        }));
        Ui.gap(p,a,12);
    }
    private void compose(){
        EditText input=new EditText(a);
        input.setHint(t("例如：雨夜书店，藏蓝配杏黄，书灯、星图、雨伞、怀表，加载时出现小猫","Rainy bookshop, navy and amber, four distinct icons…","雨の書店、紺と琥珀、異なる4つのアイコン…"));
        input.setMinLines(3);input.setMaxLines(6);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4000)});
        if(brief!=null)input.setText(brief);
        AlertDialog d=new AlertDialog.Builder(a).setTitle(t("写下装扮想法","Theme brief","テーマの希望"))
            .setMessage(t("可写配色、四个按钮、加载伙伴和不想要的元素。把导出的 ZIP 交给 AI，或自己编辑模板。制作资料不是可安装的装扮包。","Describe colors, tabs and loading art. Give the ZIP to AI or edit the template. The kit is not an installable pack.","配色やボタン、ロード画像などを記入。ZIP は AI に渡すか自分で編集してください。直接インストールはできません。"))
            .setView(input).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(t("导出制作包","Export kit","キットを保存"),null).show();
        d.getButton(-1).setOnClickListener(v->{
            brief=input.getText().toString().trim();
            if(brief.length()<3){input.setError(t("请至少写 3 个字","At least 3 characters","3文字以上"));return;}
            d.dismiss();
            a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/zip").putExtra(Intent.EXTRA_TITLE,"Pica-Library-Theme-Creator-Kit.zip"),SAVE);
        });
    }
    static byte[] read(InputStream in)throws IOException{
        if(in==null)throw new IOException();
        try(InputStream src=in;ByteArrayOutputStream buf=new ByteArrayOutputStream()){
            byte[] b=new byte[16384];int n;
            while((n=src.read(b))!=-1){if(buf.size()+n>24*1024*1024)throw new IOException("24 MiB");buf.write(b,0,n);}
            return buf.toByteArray();
        }
    }
    static void put(ZipOutputStream z,String name,String data)throws IOException{
        z.putNextEntry(new ZipEntry(name));z.write(data.getBytes(StandardCharsets.UTF_8));z.closeEntry();
    }
    static void kit(Context c,String request,OutputStream stream)throws IOException{
        if(stream==null)throw new IOException();
        try(ZipOutputStream z=new ZipOutputStream(stream)){
            put(z,"00_READ_ME_FIRST.md","按编号阅读。仅打包修改后的 template 内部文件与 assets/，不要包含 template 外层、说明或参考图。使用全新 ID。\nRead in order. Package only the edited JSON files and assets/ at archive root. Use a new ID.");
            put(z,"01_THEME_REQUEST.txt",request);
            put(z,"02_FIXED_AI_PROMPT.md",new String(read(c.getAssets().open("theme-pack-creator-prompt.txt")),StandardCharsets.UTF_8));
            put(z,"03_THEME_PACK_SPEC_V1.md",new String(read(c.getAssets().open("theme-pack-spec-v1.txt")),StandardCharsets.UTF_8));
            put(z,"REFERENCE_IMAGES.json","[]");
            put(z,"template/manifest.json","{\n  \"themeFormatVersion\": 1,\n  \"id\": \"replace-with-stable-theme-id\",\n  \"name\": \"Theme Name\",\n  \"author\": \"Theme Creator\",\n  \"version\": \"1.0.0\",\n  \"description\": \"A concise description of this visual theme.\"\n}");
            put(z,"template/palette.json","{\n  \"light\": {\n    \"primary\": \"#7457B9\",\n    \"primarySoft\": \"#E9DFFF\",\n    \"secondary\": \"#FFB8DA\",\n    \"accent\": \"#7DD3FC\",\n    \"background\": \"#F7F3FB\",\n    \"surface\": \"#FFFFFF\",\n    \"nav\": \"#F0EAF6\",\n    \"text\": \"#201E24\",\n    \"muted\": \"#68636E\",\n    \"outline\": \"#D8D2DC\",\n    \"action\": \"#E7E4EA\",\n    \"progressTrack\": \"#E9DFFF\",\n    \"progressFill\": \"#7457B9\"\n  },\n  \"dark\": {\n    \"primary\": \"#D6BCFF\",\n    \"primarySoft\": \"#503681\",\n    \"secondary\": \"#FFB8DA\",\n    \"accent\": \"#7DD3FC\",\n    \"background\": \"#15121B\",\n    \"surface\": \"#241E2C\",\n    \"nav\": \"#1D1824\",\n    \"text\": \"#F4EFF7\",\n    \"muted\": \"#C7C1CC\",\n    \"outline\": \"#49454F\",\n    \"action\": \"#2B2730\",\n    \"progressTrack\": \"#3B3150\",\n    \"progressFill\": \"#D6BCFF\"\n  }\n}");
            put(z,"template/layout.json","{\n  \"cardRadiusDp\": 20,\n  \"coverRadiusDp\": 14,\n  \"density\": \"standard\"\n}");
            put(z,"template/components.json","{\n  \"typography\": {\n    \"title\": \"comic\",\n    \"navigation\": \"rounded\"\n  },\n  \"navigation\": {\n    \"selectedEffect\": \"pill\",\n    \"iconScale\": \"standard\"\n  },\n  \"progress\": {\n    \"style\": \"mascot\",\n    \"headAsset\": \"assets/mascot-head.webp\",\n    \"motion\": \"bobble\",\n    \"effect\": \"sparkle\"\n  },\n  \"background\": {\n    \"patternAsset\": \"assets/pattern.webp\",\n    \"patternOpacityLight\": 0.1,\n    \"patternOpacityDark\": 0.08\n  },\n  \"reader\": {\n    \"chrome\": \"themed\"\n  }\n}");
            put(z,"04_ASSETS_REQUIRED.txt","assets/mascot-main.webp\nassets/mascot-head.webp\nassets/recommendation-loading.webp\nassets/empty-state.webp\nassets/nav-library.webp\nassets/nav-recommend.webp\nassets/nav-online.webp\nassets/nav-connect.webp\nassets/pattern.webp");
        }
    }
    private void toast(String text){Toast.makeText(a,text,Toast.LENGTH_LONG).show();}
    void result(int code,Uri uri){
        if(busy||(code!=SAVE&&code!=CHECK))return;
        if(code==SAVE&&brief==null){toast(t("请重新填写需求","Re-enter the brief","再入力してください"));return;}
        String request=brief;
        busy=true;
        new Thread(()->{
            try{
                if(code==SAVE){
                    kit(a,request,a.getContentResolver().openOutputStream(uri,"wt"));
                    a.runOnUiThread(()->toast(t("制作包已保存","Kit saved","保存しました")));
                }else{
                    byte[] bytes=read(a.getContentResolver().openInputStream(uri));
                    ThemePackStore.Pack pack=ThemePackStore.inspect(a,bytes);
                    a.runOnUiThread(()->confirm(pack,bytes));
                }
            }catch(Exception ex){error(code,ex);}
            finally{a.runOnUiThread(()->busy=false);}
        },"theme-document").start();
    }
    private void error(int code,Exception ex){
        a.runOnUiThread(()->toast(code==SAVE?t("保存失败，请重试","Save failed","保存失敗"):
            t("无法导入，请检查根目录、格式和大小","Check root files, format and size","構成とサイズを確認")+ (ex instanceof IllegalArgumentException?" · "+ex.getMessage():"")));
    }
    private void confirm(ThemePackStore.Pack pack,byte[] data){
        if(a.isDestroyed()||a.isFinishing())return;
        boolean enabled=StarAccessStore.enabled(a);
        AlertDialog.Builder d=new AlertDialog.Builder(a).setTitle(t("基础结构检查通过","Structure checked","構成を確認しました"))
            .setMessage(pack.name+" · "+pack.version+"\n"+pack.author+"\n"+pack.id+"\n\n"+
                (enabled?t("仅添加新 ID，不自动启用。","New IDs only. Not auto-applied.","新規 ID のみ。自動適用なし。"):
                t("仅检查，未安装。正式导入需在已解锁的正式版操作。","Not installed. Import requires an unlocked official build.","未インストール。導入には解除済みの正式版が必要です。")))
            .setNegativeButton(android.R.string.cancel,null);
        if(enabled)d.setPositiveButton(t("添加到装扮包","Add pack","追加"),(dialog,w)->new Thread(()->{
            try{
                ThemePackStore.addNew(a,data);
                a.runOnUiThread(()->{if(!a.isDestroyed()&&!a.isFinishing())a.refreshPacks();});
            }catch(Exception ex){error(CHECK,ex);}
        },"theme-add").start());
        d.show();
    }
}
