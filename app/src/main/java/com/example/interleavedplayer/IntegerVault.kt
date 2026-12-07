package com.example.interleavedplayer

import android.content.Context
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.MessageDigest
import java.util.UUID

class IntegerVault(context: Context) {
    data class Entry(
        val id:String,
        val displayName:String,
        val mimeType:String,
        val sizeBytes:Long,
        val integerDigits:Long,
        val folder:File
    ) {
        val chunkCount:Int
            get() = File(folder,"chunks").listFiles()?.count{it.name.startsWith("chunk-") && it.name.endsWith(".txt")} ?: if(File(folder,"integer.txt").exists()) 1 else 0
    }

    private val root=File(context.filesDir,"integer-vault-v2").apply{mkdirs()}
    private val indexFile=File(root,"index.tsv")
    private val restoredDir=File(context.cacheDir,"restored-media").apply{mkdirs()}
    private val chunkSize=1024*1024

    @Synchronized fun list():List<Entry>{
        if(!indexFile.exists()) return emptyList()
        return indexFile.readLines().mapNotNull{line->
            val p=line.split('\t'); if(p.size<5) return@mapNotNull null
            val f=File(root,p[0]); if(!f.isDirectory) return@mapNotNull null
            Entry(p[0],p[1],p[2],p[3].toLongOrNull()?:return@mapNotNull null,p[4].toLongOrNull()?:return@mapNotNull null,f)
        }
    }

    @Synchronized fun add(
        displayName:String,
        mimeType:String,
        input:InputStream,
        expectedSize:Long=-1L,
        progress:(Long,String)->Unit={_,_->}
    ):Entry{
        val name=displayName.replace('\t','_').replace('\n','_').ifBlank{"media.bin"}
        val mime=mimeType.replace('\t','_').replace('\n','_').ifBlank{"application/octet-stream"}
        val id=UUID.randomUUID().toString()
        val folder=File(root,id).apply{mkdirs()}
        val chunksDir=File(folder,"chunks").apply{mkdirs()}
        var total=0L
        var digits=0L
        var chunkCount=0
        val digest=MessageDigest.getInstance("SHA-256")
        try{
            val buffer=ByteArray(chunkSize)
            while(true){
                val n=readChunk(input,buffer){readInChunk->
                    val visibleTotal=total+readInChunk
                    progress(visibleTotal,"Reading chunk ${chunkCount+1} — $visibleTotal bytes")
                }
                if(n<=0) break
                digest.update(buffer,0,n)
                val bytes=buffer.copyOf(n)
                progress(total+n.toLong(),"Encoding chunk ${chunkCount+1} — $total bytes read")
                val integer=InterleavedByteIntegerCodec.encode(bytes)
                val decimal=integer.toString(10)
                File(chunksDir,"chunk-%08d.txt".format(chunkCount)).writeText(decimal,Charsets.US_ASCII)
                chunkCount++
                total+=n
                digits+=decimal.length.toLong()
                progress(total,"Stored chunk $chunkCount — $total bytes encoded")
            }
            require(total>0){"Media is empty"}
            require(expectedSize<0L || total==expectedSize){"Read $total bytes, expected $expectedSize"}
            File(folder,"meta").writeText(listOf(name,mime,total,digits,chunkCount,digest.digest().joinToString(""){"%02x".format(it)}).joinToString("\n")+"\n")
            indexFile.appendText("${id}\t${name}\t${mime}\t${total}\t${digits}\t${id}\n")
            return Entry(id,name,mime,total,digits,folder)
        }catch(t:Throwable){folder.deleteRecursively();throw t}
    }

    private fun readChunk(
        input:InputStream,
        buffer:ByteArray,
        progress:(Int)->Unit
    ):Int{
        var offset=0
        while(offset<buffer.size){
            val n=input.read(buffer,offset,buffer.size-offset)
            if(n<0) break
            if(n==0) continue
            offset+=n
            progress(offset)
        }
        return offset
    }

    private fun readIntegerFile(file:File):BigInteger{
        val s=file.readText(Charsets.US_ASCII).trim()
        require(s.isNotEmpty()&&s.all{it in '0'..'9'}){"Stored integer is invalid"}
        return BigInteger(s)
    }

    fun restore(e:Entry,progress:(Long,String)->Unit={_,_->}):File{
        val ext=e.displayName.substringAfterLast('.',"bin").replace(Regex("[^A-Za-z0-9]"),"").ifBlank{"bin"}
        val out=File(restoredDir,"${e.id}.$ext")
        val digest=MessageDigest.getInstance("SHA-256")
        var total=0L
        FileOutputStream(out).use{os->
            val chunks=File(e.folder,"chunks").listFiles()?.filter{it.name.startsWith("chunk-")&&it.name.endsWith(".txt")}.orEmpty().sortedBy{it.name}
            if(chunks.isNotEmpty()){
                chunks.forEachIndexed{index,file->
                    val bytes=InterleavedByteIntegerCodec.decode(readIntegerFile(file))
                    digest.update(bytes)
                    os.write(bytes)
                    total+=bytes.size
                    progress(total,"Recreating chunk ${index+1} of ${chunks.size}")
                }
            }else{
                val bytes=InterleavedByteIntegerCodec.decode(readIntegerFile(File(e.folder,"integer.txt")))
                digest.update(bytes);os.write(bytes);total=bytes.size.toLong()
                progress(total,"Recreating legacy integer")
            }
        }
        require(total==e.sizeBytes){"Recreated $total bytes, expected ${e.sizeBytes}"}
        val expected=readExpectedSha(e)
        if(expected!=null) require(digest.digest().joinToString(""){"%02x".format(it)}.equals(expected,true)){"SHA-256 verification failed"}
        else digest.digest()
        return out
    }

    private fun readExpectedSha(e:Entry):String?{
        val meta=File(e.folder,"meta")
        if(!meta.exists()) return null
        val lines=meta.readLines()
        return lines.getOrNull(5)?.trim()?.takeIf{it.matches(Regex("[0-9a-fA-F]{64}"))}
    }

    fun integerPreview(e:Entry,max:Int=180):String{
        val chunks=File(e.folder,"chunks").listFiles()?.filter{it.name.startsWith("chunk-")&&it.name.endsWith(".txt")}.orEmpty().sortedBy{it.name}
        val s=if(chunks.isNotEmpty())readTextLimited(chunks.first(),max) else File(e.folder,"integer.txt").readText(Charsets.US_ASCII).trim()
        return if(s.length<=max)s else s.take(max)+"…"
    }

    private fun readTextLimited(file:File,max:Int):String{
        file.inputStream().bufferedReader(Charsets.US_ASCII).use{r->
            val sb=StringBuilder()
            while(sb.length<max){
                val line=r.readLine()?:break
                sb.append(line)
            }
            return sb.toString()
        }
    }

    fun delete(e:Entry){
        e.folder.deleteRecursively()
        synchronized(this){val kept=list().filter{it.id!=e.id};indexFile.writeText(kept.joinToString(""){"${it.id}\t${it.displayName}\t${it.mimeType}\t${it.sizeBytes}\t${it.integerDigits}\t${it.id}\n"})}
    }
}

private fun OutputStream.write(bytes:ByteArray){write(bytes,0,bytes.size)}
