package org.violinmate;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.text.DateFormat;
import java.util.*;
import static org.violinmate.Lang.tr;

/** Account, version browser and explicit restore confirmation. No network on opening this page. */
final class CloudDialog {
    private static final int GREEN=0xff00695f;
    private final Main a;
    private final Context app;
    private CloudDialog(Main a){this.a=a;app=a.getApplicationContext();}
    static void show(Main a){
        a.stop();a.endQuick();new CloudDialog(a).home();
    }
    private LinearLayout column(){
        LinearLayout l=new LinearLayout(a);l.setBackgroundColor(Color.WHITE);l.setOrientation(LinearLayout.VERTICAL);
        int pad=a.dp(15);l.setPadding(pad,a.dp(8),pad,a.dp(12));return l;
    }
    private TextView label(LinearLayout l,String value,boolean strong){
        TextView t=a.text(value,strong?17:14);if(strong){t.setTypeface(Typeface.DEFAULT_BOLD);t.setTextColor(GREEN);}
        t.setPadding(a.dp(5),a.dp(3),a.dp(5),a.dp(3));t.setLineSpacing(a.dp(1),1);l.addView(t,-1,-2);return t;
    }
    private EditText field(LinearLayout l,String title,String example,int type){
        label(l,title,false);EditText t=new EditText(a);t.setSingleLine();t.setInputType(type|InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        t.setHint(example);t.setTextSize(16);t.setTextColor(0xff183a34);t.setHintTextColor(0xff63766f);
        t.setBackground(a.box(0xfff1f6f4));t.setPadding(a.dp(10),0,a.dp(10),0);t.setMinHeight(a.dp(48));t.setSaveEnabled(false);t.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=a.dp(8);l.addView(t,p);return t;
    }
    private Button action(LinearLayout l,String title,boolean primary){
        Button b=new Button(a);b.setAllCaps(false);b.setText(title);b.setTextSize(15);b.setTextColor(primary?Color.WHITE:GREEN);
        b.setGravity(Gravity.CENTER);b.setStateListAnimator(null);b.setBackground(a.box(primary?GREEN:0xffe5f3ef));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=a.dp(9);l.addView(b,p);return b;
    }
    private AlertDialog page(String title,LinearLayout l){
        return new AlertDialog.Builder(a,android.R.style.Theme_Material_Light_Dialog_Alert).setTitle(title).setView(a.scroll(l)).setNegativeButton(tr("关闭","Close"),null).show();
    }
    private static String date(long stamp){
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.MEDIUM,Lang.english()?Locale.US:Locale.SIMPLIFIED_CHINESE).format(new Date(stamp));
    }
    private void home(){
        if(!CloudSync.enabled(a)){connect();return;}
        LinearLayout form=column();SharedPreferences s=CloudSync.prefs(app);
        TextView headline=label(form,"",true);
        TextView server=label(form,tr("正在读取本机账号…","Reading local account…"),false);
        TextView timestamp=label(form,"",false);
        SharedPreferences.OnSharedPreferenceChangeListener monitor=(prefs,key)->{
            headline.setText(prefs.getBoolean("failed",false)?tr("上次同步失败 · 等待重试","Last backup failed · Retry pending"):
                CloudSync.pending(app)?tr("有更改等待上传","Changes pending"):tr("自动备份已开启","Automatic backup is on"));
            long stamp=prefs.getLong("timestamp",0);
            timestamp.setText(stamp==0?tr("尚无成功上传记录","No successful uploads yet"):tr("上次成功：","Last upload: ")+date(stamp));
        };
        s.registerOnSharedPreferenceChangeListener(monitor);monitor.onSharedPreferenceChanged(s,null);
        label(form,tr("本机保存完整曲库。更改后自动备份到 Nextcloud /ViolinMate/，断网后重试。其他设备的版本请手动恢复。",
                "The library stays on this device. Changes are backed up to /ViolinMate/ and retried when online. Restore other devices’ versions manually."),false);
        Button backup=action(form,tr("立即备份","Back up now"),true);
        Button restore=action(form,tr("从 Nextcloud 恢复","Restore from Nextcloud"),false);
        Button clear=action(form,tr("断开账号 · 仅存本地","Disconnect · Local only"),false);
        AlertDialog d=page(tr("Nextcloud 同步","Nextcloud backup"),form);
        d.setOnDismissListener(ignored->s.unregisterOnSharedPreferenceChangeListener(monitor));
        CloudSync.io.execute(()->{
            try{CloudAccount account=CloudSync.account(app);a.runOnUiThread(()->{if(d.isShowing())server.setText(account.user+"\n"+account.server);});}
            catch(IOException e){a.runOnUiThread(()->{if(d.isShowing())server.setText(tr("请断开后重新连接账号","Disconnect and reconnect your account"));});}
        });
        backup.setOnClickListener(v->{d.dismiss();now();});
        restore.setOnClickListener(v->{d.dismiss();browse();});
        clear.setOnClickListener(v->new AlertDialog.Builder(a,android.R.style.Theme_Material_Light_Dialog_Alert).setTitle(tr("断开 Nextcloud？","Disconnect Nextcloud?"))
            .setMessage(tr("停止后续同步，移除本机保存的账号。不会删除本机资料或云端备份。","Stop future backups and remove this device’s credentials. Local scores and remote backups will remain."))
            .setNegativeButton(tr("取消","Cancel"),null).setPositiveButton(tr("断开","Disconnect"),(dialog,i)->{
                d.dismiss();run(tr("正在断开…","Disconnecting…"),()->{CloudSync.disconnect(app);return ()->a.hint(tr("已切换为仅本地","Local only"));});
            }).show());
    }
    private void connect(){
        LinearLayout form=column();label(form,tr("当前仅存本机","Local only"),true);
        label(form,tr("连接后自动备份乐谱、标注、草稿、教材照片和练习设置。不含录音和密码。",
                "Back up scores, annotations, drafts, photos and practice settings. No audio or passwords."),false);
        EditText server=field(form,tr("Nextcloud 站点地址","Nextcloud server"),"https://cloud.example.com",InputType.TYPE_TEXT_VARIATION_URI);
        EditText user=field(form,tr("账号 ID（不是显示名）","User ID (not display name)"),tr("用户名","Username"),InputType.TYPE_TEXT_VARIATION_NORMAL);
        EditText password=field(form,tr("应用专用密码","App password"),tr("粘贴应用密码","Paste app password"),InputType.TYPE_TEXT_VARIATION_PASSWORD);
        label(form,tr("在 Nextcloud「个人设置 → 安全」创建应用密码。请填写 HTTPS 或 HTTP 站点地址，不是 WebDAV 文件地址。",
                "Use the HTTPS or HTTP site root, not the WebDAV URL. Create an app password in Nextcloud → Personal settings → Security."),false);
        label(form,tr("云端 /ViolinMate/ 保存普通 ZIP，服务器可读取。此设备保留最近 5 份自动备份，手动备份不会自动删除。同步可使用移动流量。",
                "Backups are ZIP files readable by your server in /ViolinMate/. Keeps this installation’s last 5 automatic backups. Manual versions are not pruned. Mobile data may be used."),false);
        AlertDialog d=new AlertDialog.Builder(a,android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle("Nextcloud").setView(a.scroll(form)).setNegativeButton(tr("取消","Cancel"),null)
                .setPositiveButton(tr("连接并自动备份","Connect & back up"),null).show();
        Button save=d.getButton(AlertDialog.BUTTON_POSITIVE);save.setAllCaps(false);save.setTextColor(GREEN);
        save.setOnClickListener(v->{
            final CloudAccount account;
            try{account=new CloudAccount(server.getText().toString().trim(),user.getText().toString().trim(),password.getText().toString().trim());}
            catch(IOException e){a.message(tr("请检查账号信息","Check account details"),e.getMessage());return;}
            if(account.server.startsWith("http://")){
                new AlertDialog.Builder(a,android.R.style.Theme_Material_Light_Dialog_Alert)
                    .setTitle(tr("使用未加密的 HTTP？","Use unencrypted HTTP?"))
                    .setMessage(account.server+"\n\n"+tr("应用密码、谱图和备份将以明文传输，包括今后的自动同步。仅在可信网络中使用，建议优先使用 HTTPS。",
                            "Your app password, photos and backups will travel unencrypted, including future automatic backups. Use only on trusted networks. HTTPS is recommended."))
                    .setNegativeButton(tr("取消","Cancel"),null)
                    .setPositiveButton(tr("使用 HTTP","Use HTTP"),(warning,i)->link(account,d,password)).show();
            }else link(account,d,password);
        });
    }
    private void link(CloudAccount account,AlertDialog d,EditText password){
        password.setText("");
        run(tr("正在验证 Nextcloud…","Checking Nextcloud…"),()->{
                CloudSync.setup(app,account);
                // The network-constrained persistent job is already scheduled as a fallback.
                CloudSync.io.execute(()->{
                    try{if(CloudSync.pending(app))CloudSync.sync(app,false);}
                    catch(IOException|RuntimeException ignored){/* home() reflects retry state */}
                });
                return ()->{d.dismiss();home();};
        });
    }
    private void now(){
        run(tr("正在备份曲库…","Backing up library…"),()->{
            try{CloudSync.sync(app,true);}finally{if(CloudSync.pending(app))CloudSync.schedule(app,30000);}
            return ()->{home();a.hint(tr("已备份到 Nextcloud","Backup complete"));};
        });
    }
    private void browse(){
        run(tr("正在查找备份…","Finding backups…"),()->{
            Nextcloud remote=new Nextcloud(CloudSync.account(app));List<Nextcloud.Item> versions=remote.list();
            return ()->{
                if(versions.isEmpty()){a.message("Nextcloud",tr("/ViolinMate/ 中还没有琴伴备份。","No ViolinMate backups found in /ViolinMate/."));return;}
                String[] rows=new String[versions.size()];String device=CloudSync.prefs(app).getString("device","");
                for(int i=0;i<rows.length;i++){
                    Nextcloud.Item item=versions.get(i);boolean local=item.name.startsWith("vm-"+device+"-");
                    rows[i]=date(item.modified)+"\n"+(local?tr("本机","This device"):tr("设备 ","Device ")+item.name.substring(3,9))+" · "+(item.size<0?"ZIP":Formatter.formatFileSize(a,item.size));
                }
                new AlertDialog.Builder(a,android.R.style.Theme_Material_Light_Dialog_Alert).setTitle(tr("选择备份版本","Choose a backup")).setItems(rows,(d,i)->download(versions.get(i)))
                    .setNegativeButton(tr("取消","Cancel"),null).show();
            };
        });
    }
    private void download(Nextcloud.Item item){
        run(tr("正在下载并校验…","Downloading and checking…"),()->{
            File file=File.createTempFile("vm-in-",".zip",app.getCacheDir());boolean ready=false;
            try{
                new Nextcloud(CloudSync.account(app)).download(item.name,file);
                if(item.size>0&&item.size!=file.length())throw new IOException(tr("下载不完整","Incomplete download"));
                LibraryArchive.Info info=LibraryArchive.inspect(app,file);ready=true;
                return new Result(){public void run(){confirm(file,info);}public void discard(){file.delete();}};
            }finally{if(!ready)file.delete();}
        });
    }
    private void confirm(File file,LibraryArchive.Info info){
        boolean[] applying={false};
        AlertDialog preview=new AlertDialog.Builder(a,android.R.style.Theme_Material_Light_Dialog_Alert).setTitle(tr("恢复到本机？","Restore to this device?"))
            .setMessage(date(info.created)+"\n"+info.songs+tr(" 首曲谱 · "," scores · ")+info.photos+tr(" 张原图"," photos")+"\n\n"+
                tr("相同内容会跳过，冲突版本另存为副本。已有曲目和设置不会被覆盖。",
                   "Identical scores are skipped. Conflicts are added as copies. Existing scores and settings are not overwritten."))
            .setNegativeButton(tr("取消","Cancel"),null).setPositiveButton(tr("合并恢复","Merge & restore"),(d,i)->{
                applying[0]=true;
                run(tr("正在恢复曲库…","Restoring library…"),()->{
                    try{
                        int added=LibraryArchive.restore(app,file);
                        return ()->{
                            if(added>0)CloudSync.dirty(app);
                            Toast.makeText(a,tr("恢复完成，新增 ","Restored. Added ")+added+tr(" 首曲谱"," scores"),Toast.LENGTH_LONG).show();
                            a.recreate();
                        };
                    }finally{file.delete();}
                });
            }).create();
        preview.setOnDismissListener(d->{if(!applying[0])file.delete();});preview.show();
    }
    private interface Result extends Runnable {default void discard(){}}
    private interface Task {Result perform()throws IOException;}
    private void run(String message,Task op){
        AlertDialog busy=new AlertDialog.Builder(a,android.R.style.Theme_Material_Light_Dialog_Alert).setMessage(message).setCancelable(false).show();
        CloudSync.io.execute(()->{
            Result result;
            try{result=op.perform();}
            catch(IOException|RuntimeException failure){
                String detail=failure instanceof IOException?failure.getMessage():null;
                result=()->a.message(tr("同步未完成","Backup action failed"),detail!=null?detail:tr("请检查网络和本机剩余空间。","Check your connection and free space."));
            }
            Result finish=result;
            a.runOnUiThread(()->{if(a.isFinishing()||a.isDestroyed()){finish.discard();return;}busy.dismiss();finish.run();});
        });
    }
}
