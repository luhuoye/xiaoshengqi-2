package com.xiaoshengqi.A;
import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public class Main extends Activity {
 LinearLayout layout; TextView status; ImageView preview;
 ArrayList<Item> items=new ArrayList<>(); ArrayList<Uri> roots=new ArrayList<>();
 ArrayDeque<Item> queue=new ArrayDeque<>(); ArrayList<Slot> slots=new ArrayList<>();
 boolean decode,folder,running; int mode,done,failed,total; Uri destination;
 int algorithm=0, blockW=32, blockH=32; String seed=""; double pe=1.0;
 static final String[] ALGORITHMS={"空间曲线混淆（番茄图）","方块混淆（B）","像素混淆（C）","行像素混淆（C2）","兼容PE：行模式（PE1）","兼容PE：行+列（PE2）"};
 void chooseAlgorithm(){new AlertDialog.Builder(this).setTitle("混淆 / 解淆模式").setSingleChoiceItems(ALGORITHMS,algorithm,(d,i)->{algorithm=i;d.dismiss();refreshMode();}).setNegativeButton("取消",null).show();}
 Button algorithmButton;
 void refreshMode(){if(algorithmButton!=null)algorithmButton.setText("模式："+ALGORITHMS[algorithm]);}
 void parameters(){LinearLayout box=new LinearLayout(this);box.setOrientation(1);
 EditText se=new EditText(this);se.setHint("C / C2 密钥（须与原版一致）");se.setText(seed);box.addView(se);
 EditText bw=new EditText(this);bw.setHint("B 方块宽度");bw.setInputType(2);bw.setText(""+blockW);box.addView(bw);
 EditText bh=new EditText(this);bh.setHint("B 方块高度");bh.setInputType(2);bh.setText(""+blockH);box.addView(bh);
 EditText pd=new EditText(this);pd.setHint("PE 参数（须与原版一致）");pd.setInputType(8194);pd.setText(""+pe);box.addView(pd);
 new AlertDialog.Builder(this).setTitle("模式参数（实验性）").setView(box).setPositiveButton("保存",(d,w)->{try{int x=Integer.parseInt(bw.getText().toString()),y=Integer.parseInt(bh.getText().toString());double z=Double.parseDouble(pd.getText().toString());if(x<=0||y<=0||!Double.isFinite(z))throw new IllegalArgumentException();blockW=x;blockH=y;pe=z;seed=se.getText().toString();}catch(Exception e){Toast.makeText(this,"参数无效",Toast.LENGTH_LONG).show();}}).setNegativeButton("取消",null).show();}

 static class Item {Uri uri,parent;String name;Item(Uri u,Uri p,String n){uri=u;parent=p;name=n;}}
 public void onCreate(Bundle b){super.onCreate(b);layout=new LinearLayout(this);layout.setOrientation(1);layout.setPadding(16,16,16,16);setContentView(layout);
  TextView title=new TextView(this);title.setText("淆生器A  1.0.3  模式测试版");title.setTextSize(24);layout.addView(title);
  algorithmButton=new Button(this);layout.addView(algorithmButton);refreshMode();algorithmButton.setOnClickListener(v->{if(!running)chooseAlgorithm();});
  button("模式参数",()->parameters());
  button("多图解淆",()->choose(true,false));button("多图混淆",()->choose(false,false));
  button("文件夹混淆",()->choose(false,true));button("文件夹解淆",()->choose(true,true));
  button("预览已选图片",()->previewList());button("开始处理 / 选择保存方式",()->saveOptions());
  status=new TextView(this);status.setText("请选择图片或文件夹");layout.addView(status);
  preview=new ImageView(this);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);layout.addView(preview,new LinearLayout.LayoutParams(-1,0,1));
 }
 void button(String t,Runnable r){Button b=new Button(this);b.setText(t);layout.addView(b);b.setOnClickListener(v->{if(!running)r.run();});}
 void choose(boolean d,boolean f){decode=d;folder=f;items.clear();roots.clear();destination=null;
  Intent i=new Intent(f?Intent.ACTION_OPEN_DOCUMENT_TREE:Intent.ACTION_OPEN_DOCUMENT);
  if(!f){i.setType("image/*");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);}
  i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
  startActivityForResult(i,f?2:1);
 }
 protected void onActivityResult(int req,int res,Intent data){super.onActivityResult(req,res,data);if(res!=RESULT_OK||data==null)return;
  try{
   if(req==1){ClipData c=data.getClipData();if(c!=null){for(int i=0;i<c.getItemCount();i++)addFile(c.getItemAt(i).getUri(),null);}else if(data.getData()!=null)addFile(data.getData(),null);}
   if(req==4&&data.getData()!=null){Uri tree=data.getData(); ArrayList<Item> old=new ArrayList<>(items); items.clear(); walk(tree,DocumentsContract.getTreeDocumentId(tree),new HashSet<String>()); ArrayList<Item> found=new ArrayList<>(); for(Item a:old){for(Item z:items){if(a.uri.getAuthority().equals(z.uri.getAuthority()) && DocumentsContract.isDocumentUri(this,a.uri) && DocumentsContract.getDocumentId(a.uri).equals(DocumentsContract.getDocumentId(z.uri))){found.add(z);break;}}} items=found.size()==old.size()?found:old; if(found.size()!=old.size()){status.setText("部分图片不在授权文件夹内，请重新选择或使用文件夹功能");return;} mode=1;start();return;}
   if(req==2&&data.getData()!=null){Uri tree=data.getData();roots.add(tree);walk(tree,DocumentsContract.getTreeDocumentId(tree),new HashSet<String>());new AlertDialog.Builder(this).setMessage("已扫描文件夹。是否继续添加文件夹？").setPositiveButton("继续添加",(a,b)->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),2)).setNegativeButton("完成",null).show();}
   if(req==3){destination=data.getData();if(destination!=null)start();}
  }catch(Exception e){status.setText("读取失败："+e);}
  if(req!=3)status.setText("已选择 "+items.size()+" 张图片，"+roots.size()+" 个文件夹");
 }
 String name(Uri u){try(Cursor c=getContentResolver().query(u,new String[]{"_display_name"},null,null,null)){if(c!=null&&c.moveToFirst())return c.getString(0);}catch(Exception ignored){}return "image.png";}
 void addFile(Uri u,Uri p){for(Item x:items)if(x.uri.equals(u))return;items.add(new Item(u,p,name(u)));}
 void walk(Uri tree,String id,Set<String> seen){if(!seen.add(id))return;
  Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
  try(Cursor c=getContentResolver().query(children,new String[]{"document_id","mime_type","_display_name"},null,null,null)){
   if(c==null)return;while(c.moveToNext()){String child=c.getString(0),mime=c.getString(1),n=c.getString(2);
    Uri u=DocumentsContract.buildDocumentUriUsingTree(tree,child);
    if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime))walk(tree,child,seen);
    else if(mime!=null&&mime.startsWith("image/")){boolean exists=false;for(Item x:items)if(x.uri.equals(u))exists=true;if(!exists)items.add(new Item(u,DocumentsContract.buildDocumentUriUsingTree(tree,id),n));}
   }
  }catch(Exception e){throw new RuntimeException(e);}
 }
 void previewList(){if(items.isEmpty())return;String[] names=new String[items.size()];for(int i=0;i<names.length;i++)names[i]=items.get(i).name;
 new AlertDialog.Builder(this).setTitle("选择预览图片").setItems(names,(d,i)->{try{BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;try(InputStream s=getContentResolver().openInputStream(items.get(i).uri)){BitmapFactory.decodeStream(s,null,o);}o.inJustDecodeBounds=false;o.inSampleSize=Math.max(1,Math.max(o.outWidth,o.outHeight)/1024);try(InputStream s=getContentResolver().openInputStream(items.get(i).uri)){preview.setImageBitmap(BitmapFactory.decodeStream(s,null,o));}}catch(Exception e){status.setText("预览失败 "+e);}}).show();}
 void saveOptions(){if(items.isEmpty()){status.setText("请先选择图片");return;}
 new AlertDialog.Builder(this).setTitle("保存方式").setItems(new String[]{"替换原来图片","与原来图片共存","合并存放"},(d,i)->{
 mode=i;if(i==0){new AlertDialog.Builder(this).setMessage("替换会覆盖原图，建议先备份。仅允许替换 PNG 文件。").setPositiveButton("确认", (a,b)->start()).setNegativeButton("取消",null).show();}
 else if(i==2){Intent in=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);in.addFlags(3|64|128);startActivityForResult(in,3);}
 else {for(Item x:items)if(x.parent==null){new AlertDialog.Builder(this).setMessage("请授权包含所选图片的共同上级文件夹（含子文件夹），以便保存到原位置。").setPositiveButton("选择文件夹",(a,b)->{Intent t=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);t.addFlags(3|64|128);startActivityForResult(t,4);}).setNegativeButton("取消",null).show();return;}start();}
 }).show();}
 void start(){if(mode==0)for(Item x:items)if(!x.name.toLowerCase(Locale.ROOT).endsWith(".png")){status.setText("替换仅支持 PNG；其他格式请使用合并存放。");return;}
 running=true;done=failed=0;total=items.size();queue.clear();queue.addAll(items);slots.clear();status.setText("启动 A1–A10");
 for(int i=1;i<=10;i++)slots.add(new Slot(i));
 for(Slot s:slots)s.bind();
 }
 class Slot implements ServiceConnection{
 int index;Messenger remote;boolean bound,busy,finished;Item item;File temp;Handler handler=new Handler(Looper.getMainLooper());
 Messenger reply=new Messenger(new Handler(Looper.getMainLooper()){public void handleMessage(Message m){if(m.what!=2)return;String err=m.getData().getString("error");if(err==null)try{save(item,temp);}catch(Exception e){err=e.toString();}complete(err);}});
 Slot(int n){index=n;}
 void bind(){try{Class<?> c=Class.forName("com.xiaoshengqi.A.Worker$A"+index);bound=bindService(new Intent(Main.this,c),this,BIND_AUTO_CREATE);if(!bound)failedBind();}catch(Exception e){failedBind();}}
 void failedBind(){finished=true;check();}
 public void onServiceConnected(ComponentName n,IBinder b){remote=new Messenger(b);next();}
 public void onServiceDisconnected(ComponentName n){if(busy)complete("处理进程退出");else if(!finished){finished=true;check();}}
 void next(){if(finished)return;item=queue.poll();if(item==null){finish();return;}busy=true;
 try{temp=File.createTempFile("worker"+index,".png",getCacheDir());
 ParcelFileDescriptor in=getContentResolver().openFileDescriptor(item.uri,"r");
 ParcelFileDescriptor out=ParcelFileDescriptor.open(temp,ParcelFileDescriptor.MODE_WRITE_ONLY|ParcelFileDescriptor.MODE_TRUNCATE);
 Message m=Message.obtain(null,1);Bundle b=new Bundle();b.putParcelable("in",in);b.putParcelable("out",out);b.putBoolean("decode",decode);b.putInt("algorithm",algorithm);b.putInt("bw",blockW);b.putInt("bh",blockH);b.putString("seed",seed);b.putDouble("pe",pe);m.setData(b);m.replyTo=reply;
 try{remote.send(m);}finally{in.close();out.close();}
 status.setText("已完成 "+done+"/"+total+"，失败 "+failed+"，A"+index+" 正在处理 "+item.name);
 }catch(Exception e){complete(e.toString());}}
 void complete(String err){if(!busy)return;busy=false;if(err!=null){failed++;android.util.Log.e("xiaoshengqiA",err);}done++;if(temp!=null)temp.delete();if(remote==null){finish();return;}handler.post(()->next());}
 void finish(){if(finished)return;finished=true;if(bound){try{unbindService(this);}catch(Exception ignored){}bound=false;}check();}
 }
 void check(){for(Slot s:slots)if(!s.finished)return;
 // If all workers failed to bind, queued items remain unprocessed.
 if(!queue.isEmpty()){failed+=queue.size();done+=queue.size();queue.clear();}
 running=false;status.setText("处理结束：共 "+total+"，成功 "+(done-failed)+"，失败 "+failed);}
 void save(Item x,File f)throws Exception{
 ContentResolver cr=getContentResolver();Uri target=x.uri;
 if(mode!=0){Uri parent=mode==1?x.parent:DocumentsContract.buildDocumentUriUsingTree(destination,DocumentsContract.getTreeDocumentId(destination));
 String stem=x.name;int dot=stem.lastIndexOf('.');if(dot>0)stem=stem.substring(0,dot);
 String candidate=stem+".png";if(mode==1){
 java.util.HashSet<String> names=new java.util.HashSet<>();
 Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(parent,DocumentsContract.getDocumentId(parent));
 try(Cursor c=cr.query(children,new String[]{"_display_name"},null,null,null)){if(c!=null)while(c.moveToNext())names.add(c.getString(0));}
 int k=1; do{candidate=stem+"("+k+++").png";}while(names.contains(candidate));
 }
 // Provider creates a unique name when a collision exists.
 target=DocumentsContract.createDocument(cr,parent,"image/png",candidate);if(target==null)throw new IOException("创建文件失败");
 }
 try(InputStream in=new FileInputStream(f);OutputStream out=cr.openOutputStream(target,"wt")){
 if(out==null)throw new IOException("无法写入");byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
 }
 }
}
