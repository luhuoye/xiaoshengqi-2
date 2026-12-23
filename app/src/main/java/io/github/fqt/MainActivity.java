package io.github.fqt;
import android.graphics.Bitmap;
/** Experimental JNI bridge; signatures read from original APK DEX. */
public class MainActivity {
 static { System.loadLibrary("fqt"); }
 public native boolean nativeProcessImage(Bitmap src,Bitmap dst,boolean decode);
 public native boolean nativeProcessBlockScramble(Bitmap src,Bitmap dst,String key,int width,int height,boolean decode);
 public native boolean nativeProcessPixelScramble(Bitmap src,Bitmap dst,String key,boolean decode);
 public native boolean nativeProcessRowPixelScramble(Bitmap src,Bitmap dst,String key,boolean decode);
 public native boolean nativeProcessPE1(Bitmap src,Bitmap dst,double parameter,boolean decode);
 public native boolean nativeProcessPE2(Bitmap src,Bitmap dst,double parameter,boolean decode);
}
