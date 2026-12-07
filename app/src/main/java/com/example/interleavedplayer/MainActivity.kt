package com.example.interleavedplayer

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.io.File
import java.util.concurrent.Executors

class MainActivity:AppCompatActivity(){
 private lateinit var vault:IntegerVault
 private lateinit var list:LinearLayout
 private lateinit var status:TextView
 private lateinit var progress:ProgressBar
 private lateinit var playerView:PlayerView
 private var player:ExoPlayer?=null
 private var activeRestored:File?=null
 private val executor=Executors.newSingleThreadExecutor()
 private val picker=registerForActivityResult(ActivityResultContracts.OpenDocument()){it?.let{importFile(it)}}
 private val exporter=registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){u->activeRestored?.let{f->if(u!=null)exportFile(f,u)}}
 override fun onCreate(b:Bundle?){super.onCreate(b);vault=IntegerVault(this);buildUi();refresh()}
 private fun buildUi(){
  val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(20,20,20,20)}
  root.addView(TextView(this).apply{text="Integer Video Vault";textSize=27f})
  root.addView(TextView(this).apply{text="Persistent vault = integer only. Reconstructed media uses internal storage, not RAM, and is disposable.";setPadding(0,8,0,12)})
  root.addView(Button(this).apply{text="Import video / media";setOnClickListener{picker.launch(arrayOf("video/*","audio/*","image/*","application/octet-stream"))}})
  progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=100;progress=0;visibility=View.GONE};root.addView(progress)
  status=TextView(this).apply{setPadding(0,8,0,8)};root.addView(status)
  playerView=PlayerView(this).apply{visibility=View.GONE;useController=true;controllerShowTimeoutMs=3000;setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)}
  root.addView(playerView,LinearLayout.LayoutParams(-1,300))
  val scroll=ScrollView(this);list=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL};scroll.addView(list);root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));setContentView(root)
 }
 private fun importFile(uri:Uri){
  busy(true,"Preparing media…");executor.execute{
   try{
    val name=queryName(uri)?:"media.bin";val mime=contentResolver.getType(uri)?:"application/octet-stream"
    val size=contentResolver.openAssetFileDescriptor(uri,"r")?.use{it.length} ?: -1L
    runOnUiThread{
     progress.max=100
     progress.progress=0
     status.text=if(size>=0) "Bytes to read: ${size.withExactBytes()} — Reading media: 0 / ${size.formatBytes()}" else "Bytes to read: unknown — Reading media…"
    }
    contentResolver.openInputStream(uri).use{input->
     requireNotNull(input)
     val e=vault.add(name,mime,input,size){n,stage->runOnUiThread{
      status.text=if(size>0) "$stage — ${n.withExactBytes()} / ${size.withExactBytes()}" else "$stage — ${n.withExactBytes()}"
      if(size>0) progress.progress=((n*100L)/size).coerceIn(0L,100L).toInt() else progress.progress=0
     }}
     runOnUiThread{busy(false,"Stored successfully: ${e.chunkCount} integer chunks, ${e.integerDigits} decimal digits. Original size: ${e.sizeBytes.formatBytes()} (${e.sizeBytes} bytes).");refresh()}
    }
   }catch(t:Throwable){runOnUiThread{busy(false,"Import failed: ${t.message?:t.javaClass.simpleName}")}}
  }
 }
 private fun refresh(){
  list.removeAllViews();val entries=vault.list()
  if(entries.isEmpty()){list.addView(TextView(this).apply{text="No integer media stored yet.";setPadding(0,18,0,0)});return}
  entries.forEach{e->
   val row=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(0,12,0,12)}
   row.addView(TextView(this).apply{text="${e.displayName}\n${e.mimeType} • ${e.sizeBytes} bytes\n${e.chunkCount} integer chunks • ${e.integerDigits} decimal digits";textSize=16f})
   row.addView(TextView(this).apply{text="Integer preview: ${vault.integerPreview(e)}";textSize=12f;setPadding(0,5,0,5)})
   val buttons=LinearLayout(this)
   buttons.addView(Button(this).apply{text="Play";setOnClickListener{restore(e,true)}})
   buttons.addView(Button(this).apply{text="Export";setOnClickListener{restore(e,false)}})
   buttons.addView(Button(this).apply{text="Delete";setOnClickListener{confirmDelete(e)}})
   row.addView(buttons);list.addView(row)
  }
 }
 private fun restore(e:IntegerVault.Entry,play:Boolean){
  busy(true,"Recreating media on internal storage…");executor.execute{
   try{
    val f=vault.restore(e){n,stage->runOnUiThread{status.text="$stage — $n / ${e.sizeBytes} bytes"; if(e.sizeBytes>0) progress.progress=((n*100L)/e.sizeBytes).coerceIn(0L,100L).toInt()}}
    runOnUiThread{busy(false,"Recreated ${e.displayName} on internal storage — verified by SHA-256.");activeRestored=f;if(play&&e.mimeType.startsWith("video/"))playFile(f,e.displayName) else if(!play)exporter.launch(e.displayName) else openExternal(f,e.mimeType)}
   }catch(t:Throwable){runOnUiThread{busy(false,"Decode failed: ${t.message?:t.javaClass.simpleName}")}}
  }
 }
 private fun playFile(f:File,name:String){playerView.visibility=View.VISIBLE;player?.release();player=ExoPlayer.Builder(this).build().also{p->playerView.player=p;p.setMediaItem(MediaItem.fromUri(Uri.fromFile(f)));p.prepare();p.play();status.text="Playing $name — Media3 controls are active."}}
 private fun openExternal(f:File,mime:String){val u=FileProvider.getUriForFile(this,"$packageName.fileprovider",f);startActivity(Intent(Intent.ACTION_VIEW,u).setDataAndType(u,mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))}
 private fun exportFile(source:File,uri:Uri){busy(true,"Exporting decoded media…");executor.execute{try{contentResolver.openOutputStream(uri).use{out->requireNotNull(out);source.inputStream().use{it.copyTo(out,1024*1024)}};runOnUiThread{busy(false,"Export complete.")}}catch(t:Throwable){runOnUiThread{busy(false,"Export failed: ${t.message}")}}}}
 private fun confirmDelete(e:IntegerVault.Entry){AlertDialog.Builder(this).setTitle("Delete ${e.displayName}?").setMessage("This removes the stored integer and metadata.").setNegativeButton("Cancel",null).setPositiveButton("Delete"){_,_->vault.delete(e);refresh();status.text="Deleted ${e.displayName}"}.show()}
 private fun busy(b:Boolean,msg:String){status.text=msg;if(b)progress.progress=0;progress.visibility=if(b)View.VISIBLE else View.GONE}
 private fun queryName(u:Uri):String?=contentResolver.query(u,arrayOf("_display_name"),null,null,null)?.use{if(it.moveToFirst())it.getString(0)else null}
 private fun Long.withExactBytes():String="${formatBytes()} (${"%,d".format(this)} bytes)"
 private fun Long.formatBytes():String=when{
  this<1024L -> "$this B"
  this<1024L*1024L -> "%.1f KiB".format(this/1024.0)
  this<1024L*1024L*1024L -> "%.2f MiB".format(this/(1024.0*1024.0))
  else -> "%.2f GiB".format(this/(1024.0*1024.0*1024.0))
 }
 override fun onStop(){super.onStop();player?.pause()}
 override fun onDestroy(){player?.release();executor.shutdownNow();super.onDestroy()}
}