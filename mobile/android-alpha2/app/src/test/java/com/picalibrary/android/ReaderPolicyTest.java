package com.picalibrary.android;

import org.junit.Test;
import static org.junit.Assert.*;

public class ReaderPolicyTest {
    @Test public void paperTintPreservesAlphaAndNeutralIsIdentity(){
        assertArrayEquals(new float[]{1,0,0,0,0,0,1,0,0,0,0,0,1,0,0,0,0,0,1,0},ReaderPaper.matrix(0,0),0f);
        float[] tint=ReaderPaper.matrix(70,100);
        assertEquals(.30f,tint[0],.0001f);
        assertTrue(tint[0]>tint[6]&&tint[6]>tint[12]&&tint[12]>.2f);
        assertEquals(1f,tint[18],0f);
    }
    @Test public void oneHandTapsPreserveCenterAndIgnorePageDirection(){
        for(int mode:new int[]{0,1,2}){
            assertEquals(mode==1?1:-1,ReaderPolicy.tapDelta(0,mode,.1f,.9f));
            assertEquals(0,ReaderPolicy.tapDelta(0,mode,.5f,.9f));
            for(float x:new float[]{.1f,.5f,.9f}){
                assertEquals(1,ReaderPolicy.tapDelta(1,mode,x,.85f));
                assertEquals(-1,ReaderPolicy.tapDelta(1,mode,x,.15f));
                assertEquals(0,ReaderPolicy.tapDelta(1,mode,x,.50f));
                assertEquals(0,ReaderPolicy.tapDelta(2,mode,x,.85f));
            }
        }
    }
    @Test public void volumeButtonsAreReversibleAndNeverAutoRepeat(){
        for(boolean down:new boolean[]{false,true}){
            assertEquals(down?1:-1,ReaderPolicy.volumeDelta(0,down,0));
            assertEquals(down?-1:1,ReaderPolicy.volumeDelta(1,down,0));
            assertEquals(0,ReaderPolicy.volumeDelta(2,down,0));
            assertEquals(0,ReaderPolicy.volumeDelta(0,down,1));
        }
    }
    @Test public void scrollUsesCenterExceptForActualEdges(){
        assertEquals(2,ReaderPolicy.scrollPage(1,2,2,1,3,true,true,true));
        assertEquals(2,ReaderPolicy.scrollPage(1,2,1,1,3,true,true,false));
        assertEquals(0,ReaderPolicy.scrollPage(0,1,1,1,3,true,false,true));
        assertEquals(1,ReaderPolicy.scrollPage(0,2,1,0,4,true,true,true));
    }
    @Test public void relayoutDoesNotStealAJumpOrLoseTheLastPage(){
        assertEquals(2,ReaderPolicy.scrollPage(1,2,1,2,3,false,true,false));
        assertEquals(1,ReaderPolicy.scrollPage(1,2,2,1,3,false,true,true));
        assertEquals(1,ReaderPolicy.scrollPage(-1,-1,-1,1,3,true,false,false));
        assertEquals(0,ReaderPolicy.scrollPage(0,0,0,0,1,false,false,false));
    }
    @Test public void jumpInputIsOneBasedAndDoesNotClampErrors(){
        assertEquals(0,ReaderPolicy.pageIndex("1",178));
        assertEquals(86,ReaderPolicy.pageIndex(" ８７ ",178));
        assertEquals(177,ReaderPolicy.pageIndex("178",178));
        assertEquals(-1,ReaderPolicy.pageIndex("1",0));
        for(String s:new String[]{null,""," ","0","-1","179","1.5","1 2","99999999999999999999999"})
            assertEquals(-1,ReaderPolicy.pageIndex(s,178));
    }
    @Test public void emptyChapterHasNoNegativePosition() { assertEquals(0, ReaderPolicy.clampPage(19, 0)); }
    @Test public void shortenedChapterClampsRestoredProgress() { assertEquals(4, ReaderPolicy.clampPage(99, 5)); }
    @Test public void negativeRemoteProgressClampsToStart() { assertEquals(0, ReaderPolicy.clampPage(-3, 10)); }
    @Test public void cacheKeysSeparateAccountsAndServers() { assertNotEquals(ReaderPolicy.hash("host-a\ntoken-a"), ReaderPolicy.hash("host-a\ntoken-b")); }
    @Test public void ordinaryPagePreservesReadableResolution() { assertEquals(1, ReaderPolicy.sampleSize(1200, 1800, 1080)); }
    @Test public void oversizedImageHasBoundedDecodedPixels() { int s = ReaderPolicy.sampleSize(4000, 40000, 1080); assertTrue((long)(4000/s)*(40000/s) <= 8_000_000); }
    @Test public void persistentPhoneUrisAreRecognizedAsLocal() { assertTrue(ReaderPolicy.isLocalPageUri("content://downloads/page"));assertTrue(ReaderPolicy.isLocalPageUri("file:///storage/page.jpg")); }
    @Test public void networkPagesAreNotTreatedAsPersistentLocalFiles() { assertFalse(ReaderPolicy.isLocalPageUri("https://example.test/page.jpg"));assertFalse(ReaderPolicy.isLocalPageUri(null)); }
    @Test public void oldAckCannotEraseNewPendingBookmark() { assertFalse(ReaderPolicy.acknowledge(8, 9)); }
    @Test public void matchingAckCanClearPendingBookmark() { assertTrue(ReaderPolicy.acknowledge(9, 9)); }
}
