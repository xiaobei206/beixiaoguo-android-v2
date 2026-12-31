@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.beixiaoguo.player.v2
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class RamByteCacheTest {
 @Test fun directBuffersAndExactCoverage(){
  val c=RamByteCache(16);c.configure(128);c.put("r","w#0",4,"abcd".toByteArray(),0,4);c.put("r","w#0",8,"efgh".toByteArray(),0,4)
  assertTrue(c.usesDirectBuffers());val b=ByteArray(8);assertEquals(8,c.read("r","w#0",4,b,0,8));assertArrayEquals("abcdefgh".toByteArray(),b);assertEquals(0,c.read("r","w#0",3,b,0,1))
 }
 @Test fun intervalMergeAndNoDoubleCount(){
  val c=RamByteCache(32);c.configure(64);c.put("r","w#0",8,"abcdefgh".toByteArray(),0,8);c.put("r","w#0",4,"12345678".toByteArray(),0,8);c.put("r","w#0",16,"xy".toByteArray(),0,2)
  assertEquals(14L,c.snapshot().cachedBytes);val b=ByteArray(14);assertEquals(14,c.read("r","w#0",4,b,0,14));assertArrayEquals("12345678efghxy".toByteArray(),b)
 }
 @Test fun gapsReturnOnlyCoveredPrefix(){val c=RamByteCache(8);c.configure(64);c.put("r","w#0",0,byteArrayOf(1,2,3),0,3);c.put("r","w#0",4,byteArrayOf(5,6),0,2);val b=ByteArray(6);assertEquals(3,c.read("r","w#0",0,b,0,6))}
 @Test fun activeWindowKeepsFutureEpisodes(){
  val c=RamByteCache(8);c.configure(256);val b=byteArrayOf(1,2,3);for(i in 0..4)c.put("r","w#$i|720p",0,b,0,3)
  c.setActiveEpisode("w",1,1,3);assertEquals(5,c.snapshot().cachedEpisodes);c.setActiveEpisode("w",2,1,2);assertEquals(4,c.snapshot().cachedEpisodes)
 }
 @Test fun feedWindowRetainsCrossWorkAndUnlimitedBack(){
  val c=RamByteCache(8);c.configure(512);val b=byteArrayOf(1,2,3);c.put("r","a#0|x",0,b,0,3);c.put("r","b#0|x",0,b,0,3)
  c.setFeedWindow(setOf("b","c"),false);assertEquals(1,c.snapshot().cachedEpisodes);c.put("r","c#0|x",0,b,0,3)
  c.setFeedWindow(setOf("c","d"),true);c.put("r","d#0|x",0,b,0,3);c.setFeedWindow(emptySet(),false);assertEquals(0L,c.snapshot().cachedBytes)
 }
 @Test fun parsesContentRangeTotalLengthAndCountsWarmedFeedWorks(){
  assertEquals(10461065L,parseTotalLengthFromContentRange(mapOf("content-range" to listOf("bytes 0-4194303/10461065"))))
  assertNull(parseTotalLengthFromContentRange(mapOf("Content-Range" to listOf("bytes 0-100/*"))))
  val c=RamByteCache(16);c.configure(256)
  c.put("r","w1#0|1080p",0,byteArrayOf(1,2,3),0,3)
  c.put("r","w2#0|1080p",16,byteArrayOf(4,5,6),0,3)
  c.put("r","w3#0|1080p",0,byteArrayOf(7,8,9),0,3)
  assertEquals(2,c.countWorksWithStartBytes(setOf("w1","w2","w3")))
 }
 @Test fun fullyCachedEpisodeRequiresCompleteKnownCoverage() {
  val c=RamByteCache(4);c.configure(64)
  val scope="work#3|1080p"
  c.setResourceLength("episode-resource",scope,6L)
  c.put("episode-resource",scope,0,byteArrayOf(1,2,3,4),0,4)
  assertFalse(c.isEpisodeFullyCached("work",3))
  c.put("episode-resource",scope,4,byteArrayOf(5,6),0,2)
  assertTrue(c.isEpisodeFullyCached("work",3))
  assertFalse(c.isEpisodeFullyCached("work",4))
 }
 @Test fun knownResourceLengthPreventsBoundedReadPastEofFromOpeningUpstream() {
  val cache=RamByteCache(8);cache.configure(64)
  val scope="work#0|1080p";cache.setResourceLength("resource",scope,8L)
  var upstreamOpenCalls=0
  val factory=object:DataSource.Factory{
   override fun createDataSource():DataSource=object:DataSource{
    override fun addTransferListener(transferListener:TransferListener) = Unit
    override fun open(dataSpec:DataSpec):Long { upstreamOpenCalls++; throw IOException("unexpected upstream range request") }
    override fun read(buffer:ByteArray,offset:Int,length:Int):Int = C.RESULT_END_OF_INPUT
    override fun getUri():Uri? = null
    override fun getResponseHeaders():Map<String,List<String>> = emptyMap()
    override fun close() = Unit
   }
  }
  val source=RamCachingDataSource(factory,cache,"resource",scope)
  val length=source.open(DataSpec.Builder().setUri(Uri.parse("https://example.invalid/media.mp4")).setPosition(8L).setLength(16L).build())
  assertEquals(0L,length)
  assertEquals(C.RESULT_END_OF_INPUT,source.read(ByteArray(4),0,4))
  assertEquals(0,upstreamOpenCalls)
  source.close()
 }
 @Test fun budgetFastPathMatchesSnapshotAndPreservesResidentContent(){
  val c=RamByteCache(16);c.configure(128L)
  c.put("r","work#0|720p",0,"abcdefgh".toByteArray(),0,8)
  val before=c.snapshot()
  assertEquals(128L,c.effectiveBudgetBytes())
  c.configure(128L)
  val after=c.snapshot()
  assertEquals(before.cachedBytes,after.cachedBytes)
  assertEquals(before.cachedEpisodes,after.cachedEpisodes)
  assertEquals(after.effectiveBudgetBytes,c.effectiveBudgetBytes())
 }

 @Test fun crossSeasonAnchorRetainsNextSeasonUntilLeavingAnchor(){
  val c=RamByteCache(8);c.configure(256L)
  val b=byteArrayOf(1,2,3)
  c.put("r","s1#58|1080p",0,b,0,3)
  c.put("r","s1#59|1080p",0,b,0,3)
  c.put("r","s2#0|1080p",0,b,0,3)
  c.setCrossSeasonWorkId("s1","s2")
  c.setActiveEpisode("s1",59,1,2)
  assertTrue(c.hasCoveredByte("r","s2#0|1080p",0L))
  c.setActiveEpisode("s2",0,1,2)
  assertTrue(c.hasCoveredByte("r","s2#0|1080p",0L))
  assertFalse(c.hasCoveredByte("r","s1#59|1080p",0L))
  c.setActiveEpisode("other",0,1,2)
  assertFalse(c.hasCoveredByte("r","s2#0|1080p",0L))
 }

}