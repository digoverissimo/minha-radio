package pt.verissimo.controle;
import java.io.*;import java.net.*;import java.nio.file.*;
public class Main{public static void main(String[] a)throws Exception{
 File d=new File("/tmp/tvid");d.mkdirs();
 TvClient tv=new TvClient(d,()->new String[]{"127.0.0.1"},16467,16466);
 new HttpServer(8070,"abcdefgh",tv,Files.readAllBytes(Paths.get("assets/index.html")),Files.readAllBytes(Paths.get("assets/icon.png")),new HttpServer.Apps(){
  public String json(){return "[{\"id\":\"com.netflix.ninja\",\"name\":\"Netflix\"},{\"id\":\"com.google.android.youtube.tv\",\"name\":\"YouTube\"},{\"id\":\"com.spotify.tv.android\",\"name\":\"Spotify\"}]";}
  public byte[] icon(String p){return null;}}).start();
 tv.start();
 boolean[][] q=Qr.encode("http://controle.local:8070/r/abcdefgh/");
 try(PrintWriter w=new PrintWriter("/tmp/qr.txt")){for(boolean[] r:q){for(boolean b:r)w.print(b?1:0);w.println();}}
 Files.write(Paths.get("/tmp/mdns.bin"),Mdns.answer(InetAddress.getByName("192.168.1.50")));
 Thread.sleep(Long.MAX_VALUE);}}
