package com.arkoupdate.app

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.StaticLayout
import android.text.TextPaint
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class StoryPoster(val id:String,val title:String,val summary:String,val location:String,val date:String,
                                val photo:String,val credit:String) {
    suspend fun save(context:Context, destination:Uri?=null):Boolean = withContext(Dispatchers.IO) {
        val image=if(photo.isBlank()) null else context.imageLoader.execute(
            ImageRequest.Builder(context).data(photo).allowHardware(false).size(1800,1800).build()
        ).image?.toBitmap()
        val poster=Bitmap.createBitmap(1080,1920,Bitmap.Config.ARGB_8888)
        try {
            draw(Canvas(poster),image)
            val resolver=context.contentResolver
            val uri=destination ?: if(Build.VERSION.SDK_INT>=29) {
                val values=ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME,"Arko-"+System.currentTimeMillis()+".png")
                    put(MediaStore.Images.Media.MIME_TYPE,"image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/Arko Update")
                    put(MediaStore.Images.Media.IS_PENDING,1)
                }
                checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values))
            } else error("Choose a file first")
            try {
                check(resolver.openOutputStream(uri,"w")?.use { poster.compress(Bitmap.CompressFormat.PNG,100,it) }==true)
                if(destination==null && Build.VERSION.SDK_INT>=29) {
                    check(resolver.update(uri,ContentValues().apply{put(MediaStore.Images.Media.IS_PENDING,0)},null,null)>0)
                }
            } catch(e:Exception) {
                if(destination==null)resolver.delete(uri,null,null)
                throw e
            }
            image!=null || photo.isBlank()
        } finally { poster.recycle() }
    }

    private fun draw(c:Canvas,image:Bitmap?) {
        val navy=Color.rgb(4,19,38)
        val red=Color.rgb(255,59,78)
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        c.drawColor(navy)
        image?.let {
            val scale=maxOf(1080f/it.width,1510f/it.height)
            val w=scale*it.width
            val h=scale*it.height
            val x=(1080-w)*.42f
            val y=(1510-h)*.05f
            c.drawBitmap(it,null,RectF(x,y,x+w,y+h),p)
            p.shader=LinearGradient(0f,0f,0f,1510f,intArrayOf(0x80041326.toInt(),0x00041326,0x20041326,navy),floatArrayOf(0f,.22f,.48f,1f),Shader.TileMode.CLAMP)
            c.drawRect(0f,0f,1080f,1920f,p)
            p.shader=null
        }
        fun block(text:String,size:Float,bold:Boolean,lines:Int)=StaticLayout.Builder.obtain(
            text,0,text.length,TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color=if(bold)Color.WHITE else 0xffdfebf8.toInt()
                textSize=size;typeface=if(bold)Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            },950).setMaxLines(lines).setEllipsize(android.text.TextUtils.TruncateAt.END)
            .setLineSpacing(4f,1.05f).build()
        val body=block(summary,43f,false,4)
        var headline=block(title,74f,true,4)
        if(headline.getEllipsisCount(headline.lineCount-1)>0)headline=block(title,56f,true,5)
        val top=1728f-headline.height-(if(summary.isBlank())0 else body.height+24)
        p.shader=LinearGradient(0f,top-510,0f,top+100,0x00041326,navy,Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,1080f,1920f,p);p.shader=null
        p.color=red
        val logo=Path().apply {
            moveTo(65f,152f);lineTo(102f,90f);lineTo(139f,152f);lineTo(121f,152f)
            lineTo(102f,119f);lineTo(83f,152f);close()
            moveTo(91f,152f);lineTo(102f,133f);lineTo(113f,152f);close()
        }
        c.drawPath(logo,p)
        p.textSize=61f;p.typeface=Typeface.DEFAULT_BOLD;p.color=Color.WHITE
        c.drawText("Arko",148f,149f,p)
        p.color=red;c.drawText("Update",148f+p.measureText("Arko"),149f,p)
        val pin=top-60f
        c.drawPath(Path().apply {
            moveTo(86f,pin+23);cubicTo(23f,pin-42,149f,pin-42,86f,pin+23);close()
        },p)
        p.color=navy;c.drawCircle(86f,pin-7,7f,p)
        p.color=0xffdfebf8.toInt();p.textSize=39f
        c.drawText(android.text.TextUtils.ellipsize("$location   |   $date",TextPaint(p),890f,android.text.TextUtils.TruncateAt.END).toString(),126f,pin+10,p)
        c.save();c.translate(65f,top)
        headline.draw(c)
        c.translate(0f,headline.height+24f)
        if(summary.isNotBlank())body.draw(c)
        c.restore()
        if(image!=null && credit.isNotBlank()){
            p.color=0x55ffffff;c.drawRect(65f,1790f,1015f,1792f,p)
            p.color=0xffc0d0e4.toInt();p.textSize=27f;p.typeface=Typeface.DEFAULT
            c.drawText(android.text.TextUtils.ellipsize("Photo · $credit",TextPaint(p),950f,android.text.TextUtils.TruncateAt.END).toString(),65f,1841f,p)
        }
    }
}
