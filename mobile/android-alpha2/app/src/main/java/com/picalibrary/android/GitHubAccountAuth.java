package com.picalibrary.android;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** GitHub account authentication for Star access. Tokens are never persisted. */
final class GitHubAccountAuth {
    static final String CLIENT_ID="Iv23li2rIouPPVGgMoyI";
    private static final String REPOSITORY="Saber-Alter-Lily/pica-library";
    private static final String GITHUB_API_VERSION="2022-11-28";
    private GitHubAccountAuth(){}

    private static final String VERIFY_URL="https://github.com/login/device";
    static final class Poll {
        final long until;
        long minimum, delay;
        Poll(long now,int seconds,int interval){
            if(seconds<=0)throw new IllegalArgumentException("GitHub 登录验证码已过期，请重新开始");
            until=now+seconds*1000L;
            minimum=delay=Math.max(5,interval)*1000L;
        }
        long waitMillis(long now){return Math.min(delay,Math.max(0L,until-now));}
        void retry(){delay=Math.max(minimum,Math.min(60000L,delay*2L));}
        void ready(boolean slower){
            if(slower)minimum+=5000L;
            delay=minimum;
        }
    }
    static boolean transientFailure(Exception error){
        return error instanceof SocketTimeoutException || error instanceof UnknownHostException
            ||error instanceof SocketException || error instanceof EOFException || error instanceof Busy;
    }
    private static final class Busy extends IOException {
        Busy(int status){super("GitHub 登录请求失败（HTTP "+status+"）");}
    }
    interface Callback {
        void code(String userCode,String verificationUri);
        void done(boolean ok,String message);
        default void polling(boolean active){}
        default void verifying(){}
        default void deadline(long until){}
        default void offline(boolean retrying){}
        default boolean cancelled(){return false;}
    }

    static boolean configured(){return !CLIENT_ID.trim().isEmpty();}

    static void start(Context context,Callback callback){
        Context app=context.getApplicationContext();
        if(!configured()){
            callback.done(false,"GitHub 账号认证尚未配置：请先为 Pica Library 注册 GitHub App");
            return;
        }
        new Thread(()->{
            try{
                Verified identity=authenticate(callback,url->(HttpURLConnection)new URL(url).openConnection());
                if(identity==null||callback.cancelled())return;
                main(()->{
                    if(callback.cancelled())return;
                    StarAccessStore.installAuthenticatedProof(app,identity.login,identity.id);
                    callback.done(true,"GitHub Star 已验证");
                });
            }catch(Exception e){
                String message=transientFailure(e)
                        ?LocalizedText.ui(app,"无法连接 GitHub，请检查网络后重试。","Cannot reach GitHub. Check your connection and retry.","GitHub に接続できません。接続を確認して再試行してください。")
                        :e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();
                main(()->{if(!callback.cancelled())callback.done(false,"GitHub 账号验证失败："+message);});
            }
        },"pica-github-account-auth").start();
    }

    interface Transport {
        HttpURLConnection connect(String url)throws IOException;
        default void waitFor(long millis)throws InterruptedException{Thread.sleep(millis);}
    }
    // No token or transport escapes this worker. Only a verified identity may be committed.
    static Verified authenticate(Callback callback,Transport http)throws Exception{
        if(callback.cancelled())return null;
        JSONObject start=postForm(http,"https://github.com/login/device/code","client_id="+enc(CLIENT_ID));
        String deviceCode=start.optString("device_code","").trim();
        String userCode=start.optString("user_code","").trim();
        String verificationUri=start.optString("verification_uri","").trim();
        Poll poll=new Poll(android.os.SystemClock.elapsedRealtime(),start.optInt("expires_in",900),start.optInt("interval",5));
        if(deviceCode.isEmpty()||userCode.isEmpty()||!VERIFY_URL.equals(verificationUri))throw new IOException("GitHub 登录启动响应不完整");
        main(()->{if(!callback.cancelled()){callback.deadline(poll.until);callback.code(userCode,verificationUri);}});
        boolean offline=false;
        while(!callback.cancelled()){
            long wait=poll.waitMillis(android.os.SystemClock.elapsedRealtime());
            if(wait==0)break;
            http.waitFor(wait);
            if(callback.cancelled())return null;
            if(android.os.SystemClock.elapsedRealtime()>=poll.until)break;
            JSONObject token;
            callback.polling(true);
            try{
                token=postForm(http,"https://github.com/login/oauth/access_token","client_id="+enc(CLIENT_ID)+"&device_code="+enc(deviceCode)+"&grant_type="+enc("urn:ietf:params:oauth:grant-type:device_code"));
            }catch(IOException outage){
                callback.polling(false);
                if(!transientFailure(outage))throw outage;
                if(!offline)main(()->callback.offline(true));
                offline=true;poll.retry();continue;
            }
            if(offline){offline=false;main(()->callback.offline(false));}
            if(callback.cancelled())return null;
            String error=token.optString("error","");
            poll.ready("slow_down".equals(error));
            if("authorization_pending".equals(error)||"slow_down".equals(error)){
                callback.polling(false);
                poll.minimum=Math.max(poll.minimum,token.optInt("interval",0)*1000L);
                poll.delay=poll.minimum;
                continue;
            }
            if("expired_token".equals(error))throw new IOException("GitHub 登录验证码已过期，请重新开始");
            if("access_denied".equals(error))throw new IOException("GitHub 登录授权已取消");
            if(!error.isEmpty())throw new IOException(token.optString("error_description",error));
            String accessToken=token.optString("access_token","").trim();
            if(accessToken.isEmpty())throw new IOException("GitHub 未返回访问令牌");
            main(()->{if(!callback.cancelled())callback.verifying();});
            // Retry only idempotent identity reads, never request another token.
            for(int retry=0;!callback.cancelled();retry++){
                try{return verify(http,accessToken,callback);}
                catch(IOException failure){
                    if(retry>=2||!transientFailure(failure))throw failure;
                    if(callback.cancelled())return null;
                    if(retry==0)main(()->{if(!callback.cancelled())callback.offline(true);});
                    http.waitFor(1000L<<retry);
                }
            }
            return null;
        }
        if(callback.cancelled())return null;
        throw new IOException("GitHub 登录验证码已过期，请重新开始");
    }

    static final class Verified {final String login;final long id;Verified(String login,long id){this.login=login;this.id=id;}}

    private static Verified verify(Transport http,String token,Callback callback)throws Exception{
        HttpURLConnection user=open(http,"https://api.github.com/user",token);
        try{
            int code=response(user);if(code!=200)throw new IOException("GitHub 账号身份读取失败（HTTP "+code+"）");
            JSONObject identity=new JSONObject(read(user));
            String login=identity.optString("login","").trim();long id=identity.optLong("id",0L);
            if(login.isEmpty()||id<=0)throw new IOException("GitHub 账号身份信息无效");
            if(callback.cancelled())return null;
            HttpURLConnection star=open(http,"https://api.github.com/user/starred/"+REPOSITORY,token);
            try{
                int starCode=response(star);
                if(starCode==404)throw new IOException("当前账号尚未 Star Pica Library，请在项目主页确认后再验证。");
                if(starCode!=204)throw new IOException("GitHub Star 身份验证失败（HTTP "+starCode+"）");
            }finally{star.disconnect();}
            return new Verified(login,id);
        }finally{user.disconnect();}
    }

    private static int response(HttpURLConnection connection)throws IOException{
        int code=connection.getResponseCode();
        if(code==502||code==503||code==504)throw new Busy(code);
        return code;
    }

    private static HttpURLConnection open(Transport http,String url,String token)throws Exception{
        HttpURLConnection c=http.connect(url);
        c.setInstanceFollowRedirects(false);c.setUseCaches(false);
        c.setConnectTimeout(15000);c.setReadTimeout(15000);c.setRequestMethod("GET");
        c.setRequestProperty("Accept","application/vnd.github+json");
        c.setRequestProperty("Authorization","Bearer "+token);
        c.setRequestProperty("X-GitHub-Api-Version",GITHUB_API_VERSION);
        c.setRequestProperty("User-Agent","Pica-Library-Android");
        return c;
    }

    private static JSONObject postForm(Transport http,String url,String form)throws Exception{
        HttpURLConnection c=http.connect(url);
        c.setInstanceFollowRedirects(false);c.setUseCaches(false);
        c.setConnectTimeout(15000);c.setReadTimeout(15000);c.setRequestMethod("POST");c.setDoOutput(true);
        c.setRequestProperty("Accept","application/json");
        c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
        c.setRequestProperty("User-Agent","Pica-Library-Android");
        byte[] bytes=form.getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(bytes.length);
        try{
            try(OutputStream out=c.getOutputStream()){out.write(bytes);}
            int code=response(c);
            if(code<200||code>=300)throw new IOException("GitHub 登录请求失败（HTTP "+code+"）");
            return new JSONObject(read(c));
        }finally{c.disconnect();}
    }

    private static String read(HttpURLConnection c)throws Exception{
        InputStream raw=c.getResponseCode()>=400?c.getErrorStream():c.getInputStream();
        if(raw==null)return "{}";StringBuilder out=new StringBuilder();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(raw,StandardCharsets.UTF_8))){String line;while((line=r.readLine())!=null)out.append(line);}return out.toString();
    }
    private static String enc(String value)throws Exception{return URLEncoder.encode(value,"UTF-8");}
    private static void main(Runnable r){new Handler(Looper.getMainLooper()).post(r);}
}
