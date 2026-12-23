package io.github.fqt;
import android.graphics.Bitmap;
/** JNI bridge: class and method names must match the supplied native library. */
public class MainActivity {
 static { System.loadLibrary("fqt"); }
 public native boolean nativeProcessImage(Bitmap src, Bitmap dst, boolean decode);
}
