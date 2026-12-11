package com.newsfeed.service;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;

@Component
public class SafeHttpFetcher {
    @Value("${newsfeed.http.proxy-host:}") private String proxyHost;
    @Value("${newsfeed.http.proxy-port:0}") private int proxyPort;
    public static final long MAX_BYTES = 10L * 1024 * 1024;
    public HttpResponse<InputStream> fetch(String url, Map<String,String> headers, String warmup) throws IOException, InterruptedException {
        HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30))
                .followRedirects(HttpClient.Redirect.NEVER).cookieHandler(new CookieManager());
        if (proxyHost != null && !proxyHost.isBlank() && proxyPort > 0) {
            builder.proxy(ProxySelector.of(new InetSocketAddress(proxyHost, proxyPort)));
        }
        HttpClient client = builder.build();
        if (warmup != null && !warmup.isBlank()) fetchOne(client, URI.create(warmup), Map.of());
        URI uri = URI.create(url);
        for (int i=0;i<=5;i++) {
            validatePublicHttpUri(uri);
            HttpRequest.Builder b=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30)).header("User-Agent","Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36");
            headers.forEach(b::header);
            HttpResponse<InputStream> r=client.send(b.GET().build(), HttpResponse.BodyHandlers.ofInputStream());
            if (r.statusCode()>=200 && r.statusCode()<300) {
                if (r.headers().firstValueAsLong("Content-Length").orElse(-1)>MAX_BYTES) { r.body().close(); throw new IOException("Feed response exceeds 10 MB limit"); }
                return r;
            }
            if (!isRedirect(r.statusCode())) { r.body().close(); throw new IOException("Feed server returned HTTP "+r.statusCode()); }
            String location=r.headers().firstValue("Location").orElse(null); r.body().close();
            if (location==null) throw new IOException("Feed redirect is missing a Location header");
            if (i==5) throw new IOException("Feed exceeded 5 redirects");
            uri=uri.resolve(location);
        }
        throw new IOException("Feed redirect handling failed");
    }
    private void fetchOne(HttpClient c, URI u, Map<String,String> h) throws IOException,InterruptedException { validatePublicHttpUri(u); HttpRequest.Builder b=HttpRequest.newBuilder(u).timeout(Duration.ofSeconds(30)).header("User-Agent","NewsFeed/1.0"); h.forEach(b::header); HttpResponse<InputStream> r=c.send(b.GET().build(),HttpResponse.BodyHandlers.ofInputStream()); r.body().close(); }
    private boolean isRedirect(int s){return s==301||s==302||s==303||s==307||s==308;}
    public void validatePublicHttpUri(URI uri) throws IOException { if (!("http".equalsIgnoreCase(uri.getScheme())||"https".equalsIgnoreCase(uri.getScheme()))) throw new IOException("Feed URL must use HTTP or HTTPS"); if(uri.getHost()==null) throw new IOException("Feed URL must contain a valid hostname"); for(InetAddress a:InetAddress.getAllByName(uri.getHost())) if(a.isAnyLocalAddress()||a.isLoopbackAddress()||a.isLinkLocalAddress()||a.isSiteLocalAddress()||blocked(a)) throw new IOException("Feed hostname resolves to a blocked address: "+a.getHostAddress()); }
    private boolean blocked(InetAddress a){byte[] b=a.getAddress(); if(b.length!=4)return false; int x=b[0]&255,y=b[1]&255; return x==0||x==10||x==127||(x==169&&y==254)||(x==172&&y>=16&&y<=31)||(x==192&&y==168);}
    public InputStream limited(InputStream in){return new SizeLimitedInputStream(in,MAX_BYTES);}
    static class SizeLimitedInputStream extends FilterInputStream { final long max; long n; SizeLimitedInputStream(InputStream i,long m){super(i);max=m;} public int read()throws IOException{int x=super.read();if(x>=0)add(1);return x;} public int read(byte[]b,int o,int l)throws IOException{int x=super.read(b,o,l);if(x>0)add(x);return x;} void add(int x)throws IOException{n+=x;if(n>max)throw new IOException("Feed response exceeds 10 MB limit");} }
}
