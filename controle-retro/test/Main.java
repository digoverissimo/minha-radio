package pt.verissimo.controle;
import java.io.*;import java.net.*;import java.nio.file.*;
public class Main{public static void main(String[] a)throws Exception{
 File d=new File("/tmp/tvid");d.mkdirs();
 TvLink l=new TvLink(d,"/data/app/x/base.apk",15555);
 new HttpServer(8070,"abcdefgh",l,Files.readAllBytes(Paths.get("assets/index.html")),Files.readAllBytes(Paths.get("assets/icon.png")),new HttpServer.Tv(){
  public String apps(){return "[{\"id\":\"com.netflix.ninja\",\"name\":\"Netflix\"},{\"id\":\"com.google.android.youtube.tv\",\"name\":\"YouTube\"}]";}
  public byte[] icon(String p){return null;} public String component(String p){return p.equals("com.netflix.ninja")?p+"/.MainActivity":null;}
  public boolean on(){return true;} public int[] volume(){return new int[]{18,100};} public boolean muted(){return false;}}).start();
 l.start();Thread.sleep(Long.MAX_VALUE);}}
