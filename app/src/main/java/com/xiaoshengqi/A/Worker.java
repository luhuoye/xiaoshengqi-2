package com.xiaoshengqi.A;
import android.app.Service;
import android.content.Intent;
import android.os.*;
import android.graphics.*;
import java.io.*;
public class Worker extends Service {
 public static class A1 extends Worker {} public static class A2 extends Worker {}
 public static class A3 extends Worker {} public static class A4 extends Worker {}
 public static class A5 extends Worker {} public static class A6 extends Worker {}
 public static class A7 extends Worker {} public static class A8 extends Worker {}
 public static class A9 extends Worker {} public static class A10 extends Worker {}
 final Messenger messenger=new Messenger(new Handler(Looper.getMainLooper()){
  public void handleMessage(Message m){
   if(m.what!=1)return;
   Messenger reply=m.replyTo; Bundle b=m.getData();
   ParcelFileDescriptor in=b.getParcelable("in"), out=b.getParcelable("out");
   String error=null;
   try(InputStream is=new ParcelFileDescriptor.AutoCloseInputStream(in);
       OutputStream os=new ParcelFileDescriptor.AutoCloseOutputStream(out)){
    BitmapFactory.Options opt=new BitmapFactory.Options(); opt.inScaled=false;
    Bitmap src=BitmapFactory.decodeStream(is,null,opt);
    if(src==null)throw new IOException("无法解码图片");
    int w=src.getWidth(),h=src.getHeight();
    if((long)w*h>24000000)throw new IOException("图片过大，请单独处理（上限2400万像素）");
    Bitmap input=src.copy(Bitmap.Config.ARGB_8888,false); src.recycle();
    Bitmap dst=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
    // Experimental: original native entry point; mode and boolean semantics require device validation.
    io.github.fqt.MainActivity nativeApi=new io.github.fqt.MainActivity();
    boolean dec=b.getBoolean("decode"),ok;
    String key=b.getString("seed","");
    int bw=b.getInt("bw",32),bh=b.getInt("bh",32); double pe=b.getDouble("pe",1.0);
    switch(b.getInt("algorithm",0)){
     case 0: ok=nativeApi.nativeProcessImage(input,dst,dec);break;
     case 1: ok=nativeApi.nativeProcessBlockScramble(input,dst,key,bw,bh,dec);break;
     case 2: ok=nativeApi.nativeProcessPixelScramble(input,dst,key,dec);break;
     case 3: ok=nativeApi.nativeProcessRowPixelScramble(input,dst,key,dec);break;
     case 4: ok=nativeApi.nativeProcessPE1(input,dst,pe,dec);break;
     case 5: ok=nativeApi.nativeProcessPE2(input,dst,pe,dec);break;
     default: throw new IOException("未知模式");
    }
    input.recycle();
    if(!ok){dst.recycle();throw new IOException("原生处理失败");}
    if(!dst.compress(Bitmap.CompressFormat.PNG,100,os))throw new IOException("PNG保存失败");
    os.flush(); dst.recycle();
   }catch(Throwable e){error=e.toString();}
   Message r=Message.obtain(null,2); Bundle result=new Bundle();result.putString("error",error);r.setData(result);
   try{reply.send(r);}catch(Exception ignored){}
  }
 });
 static int gcd(int a,int b){while(b!=0){int t=a%b;a=b;b=t;}return a;}
 public IBinder onBind(Intent i){return messenger.getBinder();}
}
