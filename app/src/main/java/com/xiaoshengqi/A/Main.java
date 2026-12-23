package com.xiaoshengqi.A;
import android.app.*;
import android.os.*;
import android.content.*;
import android.net.Uri;
import android.provider.Settings;
import android.widget.*;
import java.io.*;
public class Main extends Activity {
 static final String ORIGINAL="io.github.fqt";
 static final Uri APK=Uri.parse("content://com.xiaoshengqi.A.original/original.apk");
 TextView status;
 public void onCreate(Bundle b){super.onCreate(b);LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(24,24,24,24);setContentView(l);
 TextView t=new TextView(this);t.setText("淆生器A  1.0.1\n原版软件内置启动版");t.setTextSize(24);l.addView(t);
 status=new TextView(this);l.addView(status);
 Button install=new Button(this);install.setText("安装内置的番茄图片混淆原版");l.addView(install);install.setOnClickListener(v->install());
 Button launch=new Button(this);launch.setText("打开原版软件");l.addView(launch);launch.setOnClickListener(v->launch());
 TextView note=new TextView(this);note.setText("原版 APK 未修改，需先由系统安装后单独运行。此版本不是十路批处理集成版。请先备份图片。\n仅在支持原版 CPU 架构的设备上使用。");l.addView(note);refresh();}
 protected void onResume(){super.onResume();if(status!=null)refresh();}
 void refresh(){status.setText(getPackageManager().getLaunchIntentForPackage(ORIGINAL)!=null?"原版已安装":"原版尚未安装或不可启动");}
 void launch(){Intent i=getPackageManager().getLaunchIntentForPackage(ORIGINAL);if(i==null){status.setText("请先安装原版");return;}try{startActivity(i);}catch(Exception e){status.setText("启动失败："+e);}}
 void install(){try{
 if(Build.VERSION.SDK_INT>=26&&!getPackageManager().canRequestPackageInstalls()){
 new AlertDialog.Builder(this).setMessage("请允许本应用安装未知应用，然后返回并再次点击安装。").setPositiveButton("设置",(d,w)->startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())))).setNegativeButton("取消",null).show();return;}
 File f=new File(getCacheDir(),"original.apk");try(InputStream in=getAssets().open("original.apk");OutputStream out=new FileOutputStream(f)){byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}
 Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(APK,"application/vnd.android.package-archive");i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(i);
 }catch(Exception e){status.setText("安装失败："+e);}}
}
