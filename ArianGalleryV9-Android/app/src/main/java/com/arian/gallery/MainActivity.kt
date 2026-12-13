package com.arian.gallery

import android.Manifest
import android.app.Dialog
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.io.*
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.Executor
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

data class MediaItem(val id: Long, val uri: Uri, val name: String, val mime: String, val bucket: String, val video: Boolean)

class MainActivity : FragmentActivity() {
    private val media = mutableListOf<MediaItem>()
    private val visible = mutableListOf<MediaItem>()
    private val selected = linkedSetOf<Uri>()
    private lateinit var root: LinearLayout
    private lateinit var grid: GridView
    private lateinit var search: EditText
    private lateinit var counter: TextView
    private lateinit var adapter: GalleryAdapter
    private var mode = "all"
    private var selecting = false
    private var viewer: Dialog? = null
    private var viewerIndex = 0
    private val privateDir by lazy { File(filesDir, "private_album").apply { mkdirs() } }
    private val requestPermission = 4001
    private val requestPrivateFile = 4002

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(246,247,251)
        window.navigationBarColor = Color.rgb(246,247,251)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        createUi()
        if (hasMediaAccess()) loadMedia() else requestMediaAccess()
    }

    private fun createUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(4))
            setBackgroundColor(Color.rgb(246,247,251))
        }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val heading = TextView(this).apply {
            text = "Arian Gallery"; textSize = 25f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(24,31,48))
        }
        counter = TextView(this).apply { textSize = 12f; setTextColor(Color.GRAY) }
        head.addView(heading, LinearLayout.LayoutParams(0, dp(42), 1f))
        head.addView(counter)
        root.addView(head)
        search = EditText(this).apply {
            hint = "جست‌وجوی عکس و ویدئو"; textSize = 14f; setSingleLine(true)
            setPadding(dp(14), 0, dp(14), 0); background = rounded(Color.WHITE, 16)
        }
        root.addView(search, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin=dp(8); bottomMargin=dp(8) })
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = filterMedia()
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        addButtonRow(listOf("همه" to { setMode("all") }, "عکس‌ها" to { setMode("photos") }, "ویدئوها" to { setMode("videos") }, "سطل زباله" to { setMode("trash") }))
        addButtonRow(listOf("انتخاب" to { toggleSelection() }, "آلبوم خصوصی" to { authenticatePrivate() }, "افزودن خصوصی" to { choosePrivateFile() }))
        grid = GridView(this).apply {
            numColumns=3; horizontalSpacing=dp(5); verticalSpacing=dp(5)
            stretchMode=GridView.STRETCH_COLUMN_WIDTH
            selector=android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        }
        root.addView(grid, LinearLayout.LayoutParams(-1,0,1f).apply { topMargin=dp(10); bottomMargin=dp(8) })
        adapter = GalleryAdapter()
        grid.adapter=adapter
        grid.setOnItemClickListener { _,_,position,_ ->
            val item=visible.getOrNull(position) ?: return@setOnItemClickListener
            if (selecting) toggleItem(item) else showViewer(position)
        }
        grid.setOnItemLongClickListener { _,_,position,_ ->
            if (!selecting) { selecting=true; selected.clear() }
            visible.getOrNull(position)?.let { selected.add(it.uri) }
            updateCounter(); adapter.notifyDataSetChanged(); true
        }
        addButtonRow(listOf("حذف / بازیابی" to { trashOrRestore() }, "ویرایش" to { editSelected() }, "اشتراک" to { shareSelected() }))
        setContentView(root)
        updateCounter()
    }

    private fun addButtonRow(actions: List<Pair<String, () -> Unit>>) {
        val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        actions.forEach { (label, action) ->
            val b=Button(this).apply {
                text=label; textSize=11f; isAllCaps=false
                setTextColor(Color.rgb(40,62,105)); background=rounded(Color.WHITE,13)
                setPadding(dp(2),0,dp(2),0); setOnClickListener { action() }
            }
            row.addView(b, LinearLayout.LayoutParams(0,dp(42),1f).apply { marginEnd=dp(4); bottomMargin=dp(4) })
        }
        root.addView(row)
    }

    private fun rounded(color:Int, radius:Int)=GradientDrawable().apply { setColor(color); cornerRadius=dp(radius).toFloat() }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private fun setMode(value:String) { mode=value; selecting=false; selected.clear(); filterMedia() }

    private fun mediaPermissions():Array<String> = when {
        Build.VERSION.SDK_INT>=34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VIDEO,Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT>=33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    private fun hasMediaAccess()=mediaPermissions().any { checkSelfPermission(it)==PackageManager.PERMISSION_GRANTED }
    private fun requestMediaAccess()=requestPermissions(mediaPermissions(),requestPermission)

    override fun onRequestPermissionsResult(requestCode:Int, permissions:Array<out String>, results:IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,results)
        if(requestCode==requestPermission) {
            if(results.any { it==PackageManager.PERMISSION_GRANTED }) loadMedia()
            else toast("برای نمایش فایل‌ها مجوز عکس‌ها یا ویدئوها لازم است.")
        }
    }

    private fun loadMedia() {
        media.clear()
        val collection=MediaStore.Files.getContentUri("external")
        val projection=arrayOf(MediaStore.Files.FileColumns._ID,MediaStore.MediaColumns.DISPLAY_NAME,MediaStore.MediaColumns.MIME_TYPE,MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME,MediaStore.Files.FileColumns.MEDIA_TYPE)
        val clauses=mutableListOf("("+MediaStore.Files.FileColumns.MEDIA_TYPE+"=? OR "+MediaStore.Files.FileColumns.MEDIA_TYPE+"=?)")
        val args=mutableListOf(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString())
        if(Build.VERSION.SDK_INT>=30) {
            clauses.add(MediaStore.MediaColumns.IS_TRASHED+"=?")
            args.add(if(mode=="trash") "1" else "0")
        }
        try {
            contentResolver.query(collection,projection,clauses.joinToString(" AND "),args.toTypedArray(),MediaStore.MediaColumns.DATE_ADDED+" DESC")?.use { c ->
                val id=c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val name=c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mime=c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val bucket=c.getColumnIndex(MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME)
                val type=c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                while(c.moveToNext()) {
                    val fileId=c.getLong(id)
                    val isVideo=c.getInt(type)==MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val base=if(isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    media.add(MediaItem(fileId,ContentUris.withAppendedId(base,fileId),c.getString(name) ?: "",c.getString(mime) ?: "",if(bucket>=0) c.getString(bucket) ?: "بدون آلبوم" else "بدون آلبوم",isVideo))
                }
            }
        } catch(e:Exception) { toast("خطا در خواندن رسانه‌ها: "+(e.localizedMessage ?: "نامشخص")) }
        filterMedia()
    }

    private fun filterMedia() {
        if(!::adapter.isInitialized) return
        val q=search.text?.toString()?.trim()?.lowercase() ?: ""
        visible.clear()
        visible.addAll(media.filter {
            val kind=when(mode) { "photos"->!it.video; "videos"->it.video; else->true }
            kind && (q.isEmpty() || it.name.lowercase().contains(q) || it.bucket.lowercase().contains(q))
        })
        adapter.notifyDataSetChanged(); updateCounter()
    }
    private fun updateCounter() { if(::counter.isInitialized) counter.text=if(selecting) selected.size.toString()+" انتخاب" else visible.size.toString()+" مورد" }
    private fun toggleSelection() { selecting=!selecting; if(!selecting) selected.clear(); updateCounter(); adapter.notifyDataSetChanged() }
    private fun toggleItem(item:MediaItem) { if(!selected.add(item.uri)) selected.remove(item.uri); updateCounter(); adapter.notifyDataSetChanged() }

    private fun trashOrRestore() {
        if(selected.isEmpty()) { toast("ابتدا فایل‌ها را انتخاب کن."); return }
        if(Build.VERSION.SDK_INT<30) { toast("سطل زباله سیستمی به Android 11 یا بالاتر نیاز دارد."); return }
        try {
            val request=MediaStore.createTrashRequest(contentResolver,selected.toList(),mode!="trash")
            startIntentSenderForResult(request.intentSender,5501,null,0,0,0)
        } catch(e:Exception) { toast("درخواست سیستم اجرا نشد: "+(e.localizedMessage ?: "")) }
    }

    @Deprecated("System media confirmation result")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==5501) { selected.clear(); selecting=false; loadMedia() }
        if(requestCode==requestPrivateFile && resultCode==RESULT_OK) data?.data?.let { encryptIntoPrivate(it) }
    }

    private fun editSelected() {
        val uri=selected.firstOrNull() ?: run { toast("یک عکس را انتخاب کن."); return }
        val item=media.firstOrNull { it.uri==uri }
        if(item?.video==true) { toast("ویرایش ویدئو در ویرایشگر داخلی هنوز پیاده‌سازی نشده است."); return }
        try {
            val edit=Intent(Intent.ACTION_EDIT).apply {
                setDataAndType(uri,item?.mime ?: "image/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(edit,"ویرایش عکس با"))
        } catch(_:Exception) { toast("ویرایشگر سازگار پیدا نشد.") }
    }
    private fun shareSelected() {
        if(selected.isEmpty()) { toast("ابتدا فایل‌ها را انتخاب کن."); return }
        val send=Intent(Intent.ACTION_SEND_MULTIPLE).apply { type="*/*"; putParcelableArrayListExtra(Intent.EXTRA_STREAM,ArrayList(selected)); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        startActivity(Intent.createChooser(send,"اشتراک‌گذاری"))
    }

    private fun showViewer(position:Int) { if(visible.isEmpty()) return; viewerIndex=position.coerceIn(0,visible.lastIndex); renderViewer() }
    private fun renderViewer() {
        val item=visible.getOrNull(viewerIndex) ?: return
        viewer?.dismiss()
        val d=Dialog(this,android.R.style.Theme_Black_NoTitleBar_Fullscreen); viewer=d
        val frame=FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val content:View=if(item.video) VideoView(this).apply { setVideoURI(item.uri); setOnPreparedListener { it.isLooping=false; start() } }
            else ImageView(this).apply { scaleType=ImageView.ScaleType.FIT_CENTER; setImageURI(item.uri) }
        frame.addView(content,FrameLayout.LayoutParams(-1,-1))
        val bar=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; setPadding(dp(10),dp(8),dp(10),dp(8)); setBackgroundColor(0x66000000) }
        bar.addView(TextView(this).apply { text="✕"; textSize=22f; setTextColor(Color.WHITE); setPadding(dp(12),dp(8),dp(12),dp(8)); setOnClickListener { d.dismiss() } })
        bar.addView(TextView(this).apply { text=item.name; textSize=13f; setTextColor(Color.WHITE); maxLines=1 },LinearLayout.LayoutParams(0,-2,1f))
        bar.addView(TextView(this).apply { text="ویرایش"; setTextColor(Color.WHITE); setPadding(dp(12),dp(8),dp(8),dp(8)); setOnClickListener { selected.clear(); selected.add(item.uri); d.dismiss(); editSelected() } })
        frame.addView(bar,FrameLayout.LayoutParams(-1,dp(54),Gravity.TOP))
        var down=0f
        frame.setOnTouchListener { _,event ->
            when(event.action) {
                MotionEvent.ACTION_DOWN -> { down=event.x; true }
                MotionEvent.ACTION_UP -> { val dx=event.x-down; if(kotlin.math.abs(dx)>dp(65)) { viewerIndex=(viewerIndex+if(dx<0) 1 else -1).coerceIn(0,visible.lastIndex); renderViewer() }; true }
                else -> true
            }
        }
        d.setContentView(frame); d.show(); d.window?.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,WindowManager.LayoutParams.FLAG_FULLSCREEN)
    }

    private fun authenticatePrivate() {
        val executor:Executor=ContextCompat.getMainExecutor(this)
        val prompt=BiometricPrompt(this,executor,object:BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult) { super.onAuthenticationSucceeded(result); showPrivateAlbum() }
            override fun onAuthenticationError(code:Int,message:CharSequence) { super.onAuthenticationError(code,message); toast("احراز هویت انجام نشد: "+message) }
        })
        val info=BiometricPrompt.PromptInfo.Builder().setTitle("آلبوم خصوصی Arian")
            .setSubtitle("برای مشاهده فایل‌های رمزگذاری‌شده هویت خود را تأیید کن")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL).build()
        prompt.authenticate(info)
    }

    private fun choosePrivateFile() {
        val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type="*/*"; putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("image/*","video/*")); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        try { startActivityForResult(intent,requestPrivateFile) } catch(_:Exception) { toast("انتخاب‌گر فایل در دسترس نیست.") }
    }

    private fun privateKey():SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("arian_gallery_private_v1",null) as? SecretKey)?.let { return it }
        val gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder("arian_gallery_private_v1",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build())
        return gen.generateKey()
    }

    private fun encryptIntoPrivate(uri:Uri) {
        try {
            val bytes=contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw Exception("فایل خوانده نشد")
            val mime=contentResolver.getType(uri) ?: "application/octet-stream"
            val name=contentResolver.query(uri,arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),null,null,null)?.use { if(it.moveToFirst()) it.getString(0) else null } ?: "media"
            val payload=ByteArrayOutputStream().also { out -> DataOutputStream(out).use { data ->
                val m=mime.toByteArray(); val n=name.toByteArray()
                data.writeInt(m.size); data.write(m); data.writeInt(n.size); data.write(n); data.write(bytes)
            } }.toByteArray()
            val cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,privateKey())
            DataOutputStream(FileOutputStream(File(privateDir,UUID.randomUUID().toString()+".agp"))).use { out -> out.writeInt(cipher.iv.size); out.write(cipher.iv); out.write(cipher.doFinal(payload)) }
            toast("فایل با AES-GCM رمزگذاری و در آلبوم خصوصی ذخیره شد.")
        } catch(e:Exception) { toast("ذخیره خصوصی ناموفق: "+(e.localizedMessage ?: "")) }
    }

    private data class PrivateItem(val file:File,val mime:String,val name:String,val bytes:ByteArray)
    private fun decryptPrivate(file:File):PrivateItem {
        val plain=DataInputStream(FileInputStream(file)).use { input ->
            val n=input.readInt(); require(n in 12..32); val iv=ByteArray(n); input.readFully(iv)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.DECRYPT_MODE,privateKey(),GCMParameterSpec(128,iv)); cipher.doFinal(input.readBytes())
        }
        return DataInputStream(ByteArrayInputStream(plain)).use { input ->
            val ml=input.readInt(); require(ml in 1..256); val m=ByteArray(ml); input.readFully(m)
            val nl=input.readInt(); require(nl in 1..1024); val n=ByteArray(nl); input.readFully(n)
            PrivateItem(file,String(m),String(n),input.readBytes())
        }
    }

    private fun showPrivateAlbum() {
        val files=privateDir.listFiles()?.filter { it.extension=="agp" } ?: emptyList()
        val d=Dialog(this)
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),dp(16),dp(16),dp(16)); setBackgroundColor(Color.rgb(246,247,251)) }
        box.addView(TextView(this).apply { text="آلبوم خصوصی • "+files.size+" فایل"; textSize=20f; typeface=Typeface.DEFAULT_BOLD; setTextColor(Color.BLACK) })
        val scroll=ScrollView(this)
        val list=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        files.forEach { file ->
            val row=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL; setPadding(dp(8),dp(8),dp(8),dp(8)); background=rounded(Color.WHITE,12) }
            row.addView(TextView(this).apply { text="فایل رمزگذاری‌شده"; setTextColor(Color.DKGRAY) },LinearLayout.LayoutParams(0,dp(46),1f))
            row.addView(Button(this).apply { text="نمایش"; setOnClickListener {
                try { val entry=decryptPrivate(file); if(entry.mime.startsWith("image/")) showPrivateImage(entry.bytes,entry.name) else toast("پخش امن ویدئوی خصوصی هنوز اضافه نشده است.") }
                catch(_:Exception) { toast("فایل خصوصی قابل رمزگشایی نیست.") }
            } })
            row.addView(Button(this).apply { text="حذف"; setOnClickListener { file.delete(); d.dismiss(); showPrivateAlbum() } })
            list.addView(row,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(6) })
        }
        scroll.addView(list); box.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        box.addView(Button(this).apply { text="بستن"; setOnClickListener { d.dismiss() } })
        d.setContentView(box); d.show(); d.window?.setLayout(-1,-1)
    }

    private fun showPrivateImage(bytes:ByteArray,name:String) {
        val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size) ?: run { toast("تصویر قابل نمایش نیست."); return }
        val d=Dialog(this,android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val frame=FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        frame.addView(ImageView(this).apply { setImageBitmap(bitmap); scaleType=ImageView.ScaleType.FIT_CENTER },FrameLayout.LayoutParams(-1,-1))
        frame.addView(TextView(this).apply { text="✕  "+name; textSize=16f; setTextColor(Color.WHITE); setPadding(dp(16),dp(18),dp(16),dp(18)); setOnClickListener { d.dismiss() } },FrameLayout.LayoutParams(-1,dp(60),Gravity.TOP))
        d.setContentView(frame); d.show()
    }

    private fun toast(message:String)=Toast.makeText(this,message,Toast.LENGTH_LONG).show()

    private inner class GalleryAdapter:BaseAdapter() {
        override fun getCount()=visible.size
        override fun getItem(position:Int)=visible[position]
        override fun getItemId(position:Int)=visible[position].id
        override fun getView(position:Int,convertView:View?,parent:ViewGroup):View {
            val image=(convertView as? ImageView) ?: ImageView(this@MainActivity).apply {
                scaleType=ImageView.ScaleType.CENTER_CROP; layoutParams=AbsListView.LayoutParams(-1,dp(118)); background=rounded(Color.WHITE,10)
            }
            val item=visible[position]
            image.setImageDrawable(null); image.tag=item.uri
            image.setBackgroundColor(if(selected.contains(item.uri)) Color.rgb(190,215,255) else Color.WHITE)
            Thread {
                val bitmap=try {
                    if(Build.VERSION.SDK_INT>=29) contentResolver.loadThumbnail(item.uri,android.util.Size(360,360),null)
                    else if(item.video) MediaStore.Video.Thumbnails.getThumbnail(contentResolver,item.id,MediaStore.Video.Thumbnails.MINI_KIND,null)
                    else MediaStore.Images.Thumbnails.getThumbnail(contentResolver,item.id,MediaStore.Images.Thumbnails.MINI_KIND,null)
                } catch(_:Exception) { null }
                runOnUiThread { if(image.tag==item.uri && bitmap!=null) image.setImageBitmap(bitmap) }
            }.start()
            return image
        }
    }
}