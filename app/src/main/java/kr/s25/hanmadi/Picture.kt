package kr.s25.hanmadi

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.concurrent.Executors

object Picture {
    val loader=Executors.newSingleThreadExecutor()
    fun read(input:InputStream):ByteArray {
        val limit=CompanionPolicy.MAX_BYTES
        val block=ByteArray(32768)
        val out=ByteArrayOutputStream()
        while(true) {
            val n=input.read(block)
            if(n<0) break
            require(n>0 && out.size()+n<=limit)
            out.write(block,0,n)
        }
        require(out.size()>0)
        return out.toByteArray()
    }
    fun load(input:InputStream):Bitmap {
        val bytes=read(input)
        try {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder,info,_ ->
                require(!info.isAnimated && info.mimeType in setOf("image/png","image/jpeg","image/webp"))
                val size=checkNotNull(CompanionPolicy.dimensions(info.size.width,info.size.height))
                decoder.setTargetSize(size.first,size.second)
                decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } finally { bytes.fill(0) }
    }
    fun compress(bitmap:Bitmap):ByteArray = ByteArrayOutputStream().use { out ->
        check(bitmap.compress(Bitmap.CompressFormat.JPEG,90,out))
        out.toByteArray()
    }
}
