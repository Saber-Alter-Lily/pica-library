package com.picalibrary.android;

import android.app.Application;
import android.os.Looper;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class)
public class GitHubVerificationFlowTest {
    private static final String DEVICE="https://github.com/login/device";
    private static final String POLL="https://github.com/login/oauth/access_token";
    private static final String USER="https://api.github.com/user";
    private static final String STAR=USER+"/starred/Saber-Alter-Lily/pica-library";

    // A strict request script: never open a socket or actually sleep.
    private static final class Script implements GitHubAccountAuth.Transport, GitHubAccountAuth.Callback {
        final Queue<HttpURLConnection> replies=new ArrayDeque<>();
        final List<Long> waits=new ArrayList<>();
        int checks, codes;
        long cancelAfter;
        boolean cancelled;
        Script() throws IOException {
            add(DEVICE+"/code",200,"{\"device_code\":\"fixture\",\"user_code\":\"DEMO-0000\","
                    +"\"verification_uri\":\""+DEVICE+"\",\"interval\":5,\"expires_in\":60}");
        }
        void add(String endpoint,int status,String json)throws IOException {
            replies.add(new HttpURLConnection(new URL(endpoint)){
                @Override public void connect(){fail("Unexpected real connection");}
                @Override public void disconnect(){}
                @Override public boolean usingProxy(){return false;}
                @Override public OutputStream getOutputStream(){return new ByteArrayOutputStream();}
                @Override public InputStream getInputStream(){
                    return new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));
                }
                @Override public int getResponseCode(){
                    boolean api=endpoint.startsWith(USER);
                    assertEquals(api?"GET":"POST",getRequestMethod());
                    assertEquals(api?"Bearer fixture-only":null,getRequestProperty("Authorization"));
                    assertFalse(getInstanceFollowRedirects());
                    return status;
                }
            });
        }
        void grant()throws IOException{add(POLL,200,"{\"access_token\":\"fixture-only\"}");}
        void identity()throws IOException{add(USER,200,"{\"login\":\"sample-user\",\"id\":12345}");}
        @Override public HttpURLConnection connect(String url){
            assertFalse("Extra HTTP request",replies.isEmpty());
            HttpURLConnection reply=replies.remove();
            assertEquals(reply.getURL().toString(),url);
            return reply;
        }
        @Override public void waitFor(long millis){
            waits.add(millis);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(millis,TimeUnit.MILLISECONDS);
            if(millis==cancelAfter)cancelled=true;
        }
        @Override public boolean cancelled(){return cancelled;}
        @Override public void code(String value,String uri){
            codes++;
            assertEquals("DEMO-0000",value);
            assertEquals(DEVICE,uri);
        }
        @Override public void verifying(){checks++;}
        @Override public void done(boolean ok,String message){fail("Worker must not write verification state");}
        GitHubAccountAuth.Verified run()throws Exception{
            try{return GitHubAccountAuth.authenticate(this,this);}
            finally{
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertTrue("Missing HTTP request",replies.isEmpty());
                assertEquals(1,codes);
            }
        }
    }

    @Test public void respectsLongerServerIntervalUntilApproval()throws Exception{
        Script s=new Script();
        s.add(POLL,200,"{\"error\":\"slow_down\",\"interval\":13}");
        s.add(POLL,200,"{\"error\":\"authorization_pending\"}");
        s.grant();s.identity();s.add(STAR,204,"");
        GitHubAccountAuth.Verified verified=s.run();
        assertEquals("sample-user",verified.login);
        assertEquals(12345,verified.id);
        assertEquals(Arrays.asList(5000L,13000L,13000L),s.waits);
        assertEquals(1,s.checks);
    }
    @Test public void notStarredIsNotAConnectionError()throws Exception{
        Script s=new Script();s.grant();s.identity();s.add(STAR,404,"");
        assertTrue(assertThrows(IOException.class,s::run).getMessage().contains("尚未 Star"));
        assertEquals(1,s.checks);
    }
    @Test public void denialDoesNotQueryAccount()throws Exception{
        Script s=new Script();s.add(POLL,200,"{\"error\":\"access_denied\"}");
        assertTrue(assertThrows(IOException.class,s::run).getMessage().contains("取消"));
        assertEquals(0,s.checks);
    }
    @Test public void transientFailuresOnlyRetryReadOnlyAccountChecks()throws Exception{
        Script s=new Script();s.grant();s.add(USER,503,"");s.identity();s.add(STAR,502,"");
        s.identity();s.add(STAR,204,"");
        assertEquals(12345,s.run().id);
        assertEquals(Arrays.asList(5000L,1000L,2000L),s.waits);
        assertEquals(1,s.checks);
    }
    @Test public void cancellingDuringRecoveryDropsRemainingChecks()throws Exception{
        Script s=new Script();s.grant();s.identity();s.add(STAR,504,"");s.cancelAfter=1000;
        assertNull(s.run());
        assertEquals(Arrays.asList(5000L,1000L),s.waits);
        assertEquals(1,s.checks);
    }
    @Test public void repeatedOutagesHaveAFiniteRetryBudget()throws Exception{
        Script s=new Script();s.grant();
        for(int i=0;i<3;i++)s.add(USER,503,"");
        assertTrue(GitHubAccountAuth.transientFailure(assertThrows(IOException.class,s::run)));
        assertEquals(Arrays.asList(5000L,1000L,2000L),s.waits);
    }
}
