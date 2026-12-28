package org.violinmate;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.Locale;

/** The user selects a display language per installation. Scores and filenames never change. */
final class Lang {
    private static final String[] CODES={"system","zh","en"};
    private static volatile boolean english;
    private Lang(){}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("display",Context.MODE_PRIVATE);}
    static void init(Context c){
        String code=prefs(c).getString("language","system");
        Locale locale=c.getResources().getConfiguration().getLocales().get(0);
        english="en".equals(code)||("system".equals(code)&&!"zh".equals(locale.getLanguage()));
    }
    static boolean english(){return english;}
    static String tr(String zh,String en){return english?en:zh;}
    static void choose(Main a){
        String current=prefs(a).getString("language","system");
        int selected="en".equals(current)?2:"zh".equals(current)?1:0;
        new AlertDialog.Builder(a).setTitle("语言 / Language").setSingleChoiceItems(
            new String[]{"跟随系统 / System","简体中文","English"},selected,(d,i)->{
                d.dismiss();if(i==selected)return;
                prefs(a).edit().putString("language",CODES[i]).apply();init(a);a.recreate();
            }).setNegativeButton(tr("取消","Cancel"),null).show();
    }
    static String title(String s){
        if(!english||s==null)return s;
        switch(s){
            case "换弦小练习 · 连弓、休止与三连音":return "String crossings · Slurs, rests & triplets";
            case "D 大调 · 一把位音阶":return "D major · First position";
            case "里丁 · b 小调协奏曲 Op.35 第 5–8 小节":return "Rieding · B minor Op.35, mm. 5–8";
            case "全弓":return "Whole";case "上半":return "Upper half";case "下半":return "Lower half";
            case "弓尖":return "Tip";case "弓中":return "Middle";case "弓根":return "Frog";
            case "未命名":return "Untitled";
            default:return s;
        }
    }
}
