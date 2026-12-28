package com.elitebook.reader;
import android.content.*;
import java.io.*;
import java.util.*;
public class Store{
 public static final String APP_VERSION="1.0.7";
 public static final String CATALOG_URL="https://raw.githubusercontent.com/mrbrown-mi/Elite-Book/main/catalog.tsv";
 public static final String RELEASE_URL="https://api.github.com/repos/mrbrown-mi/Elite-Book/releases/latest";
 public static final int BUNDLED_CATALOG_VERSION=2;
 public static class Book{
  public String id,title,author,cat,lang,format,url,cover,source,local;public long sizeBytes;
  public String fileName(){return id+"."+format;}
 }
 public static String hash(String s){int h=5381;for(int i=0;i<s.length();i++)h=h*33+s.charAt(i);return "b"+Integer.toHexString(h&0x7fffffff)+Integer.toHexString(s.length());}
 public static int catalogVersion(String tsv){
  if(tsv==null)return 0;
  for(String line:tsv.split("\\n")){
   line=line.trim();
   if(line.startsWith("# elite-catalog-version:"))
    try{return Integer.parseInt(line.substring(line.indexOf(':')+1).trim());}catch(Exception e){return 0;}
   if(!line.startsWith("#")&&!line.isEmpty())break;
  }
  return 0;
 }
 public static List<Book> parseCatalog(String tsv){
  List<Book> out=new ArrayList<>();
  if(tsv==null)return out;
  for(String raw:tsv.split("\\r?\\n")){
   String line=raw.replace("\uFEFF","").trim();
   if(line.isEmpty()||line.startsWith("#"))continue;
   String[] p=line.split("\\t",-1);if(p.length<8)continue;
   // Header row (title/author/category/...) is metadata, never a book.
   if(p[0].trim().equalsIgnoreCase("title")&&p[1].trim().equalsIgnoreCase("author")
       &&p[2].trim().equalsIgnoreCase("category"))continue;
   Book b=new Book();b.title=p[0].trim();b.author=p[1].trim();b.cat=p[2].trim();b.lang=p[3].trim();
   b.format=p[4].trim().toLowerCase(Locale.US);b.url=p[5].trim();b.cover=p[6].trim();b.source=p[7].trim();
   if(p.length>8)try{b.sizeBytes=Long.parseLong(p[8].trim());}catch(Exception x){}
   if(b.title.isEmpty()||b.author.isEmpty()||!b.url.startsWith("https://"))continue;
   if(!b.format.equals("pdf")&&!b.format.equals("epub"))continue;
   if(!b.lang.equals("bn")&&!b.lang.equals("en"))continue;
   b.id=hash(b.title+b.author+b.url);out.add(b);
  }
  return out;
 }
 /** Validate before a remote catalog may replace the current one. IDs are
  *  hash(title+author+url), so unchanged rows keep downloads/progress. */
 public static boolean validCatalog(String tsv,int currentVersion){
  if(tsv==null||tsv.length()<10000||tsv.length()>8000000)return false;
  if(!tsv.contains("# elite-catalog-format: 1"))return false;
  if(catalogVersion(tsv)<=currentVersion)return false;
  List<Book> books=parseCatalog(tsv);
  if(books.size()<500)return false;
  Set<String> ids=new HashSet<>();int bn=0,en=0;
  for(Book b:books){
   if(!b.url.startsWith("https://"))return false;
   if(!b.format.equals("pdf")&&!b.format.equals("epub"))return false;
   if(!b.lang.equals("bn")&&!b.lang.equals("en"))return false;
   if(b.lang.equals("bn"))bn++;else en++;
   if(!ids.add(b.id))return false;
  }
  return bn>=100&&en>=100;
 }
 public static File remoteCatalogFile(Context c){return new File(c.getFilesDir(),"catalog_remote.tsv");}
 public static String readText(File f){
  try{FileInputStream in=new FileInputStream(f);ByteArrayOutputStream o=new ByteArrayOutputStream();
   byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1)o.write(buf,0,n);in.close();
   return new String(o.toByteArray(),"UTF-8");}catch(Exception e){return null;}
 }
 public static String bundledCatalog(Context c){
  try{InputStream in=c.getAssets().open("catalog.tsv");ByteArrayOutputStream o=new ByteArrayOutputStream();
   byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1)o.write(buf,0,n);in.close();
   return new String(o.toByteArray(),"UTF-8");}catch(Exception e){return "";}
 }
 public static int currentCatalogVersion(Context c){
  int v=BUNDLED_CATALOG_VERSION;
  String cached=readText(remoteCatalogFile(c));
  if(cached!=null)v=Math.max(v,catalogVersion(cached));
  return v;
 }
 public static boolean saveRemoteCatalog(Context c,String tsv){
  if(!validCatalog(tsv,currentCatalogVersion(c)))return false;
  try{
   File tmp=new File(c.getFilesDir(),"catalog_remote.tsv.tmp");
   FileOutputStream o=new FileOutputStream(tmp);o.write(tsv.getBytes("UTF-8"));o.close();
   File dest=remoteCatalogFile(c);if(dest.exists())dest.delete();
   if(!tmp.renameTo(dest))return false;
   prefs(c).edit().putInt("catalogVersion",catalogVersion(tsv))
    .putInt("catalogCount",parseCatalog(tsv).size())
    .putLong("catalogUpdatedAt",System.currentTimeMillis()).apply();
   return true;
  }catch(Exception e){return false;}
 }
 public static String catalogText(Context c){
  String cached=readText(remoteCatalogFile(c));
  // Cached remote wins only when newer than bundled; a future app update
  // shipping a newer bundled list is never rolled back. Offline: cache.
  if(cached!=null&&catalogVersion(cached)>BUNDLED_CATALOG_VERSION
      &&parseCatalog(cached).size()>=500)return cached;
  return bundledCatalog(c);
 }
 /** Catalog books only — imported files are not counted (1215, not 1217). */
 public static int catalogCount(Context c){return parseCatalog(catalogText(c)).size();}
 public static List<Book> catalog(Context c){
  String text=catalogText(c);
  List<Book> out=parseCatalog(text);
  // imported
  SharedPreferences sp=prefs(c);
  for(String s:sp.getStringSet("imported",new HashSet<String>())){
   String[] p=s.split("\\|",-1);if(p.length<4)continue;
   Book b=new Book();b.id=p[0];b.title=p[1];b.format=p[2];b.local=p[3];b.author="Imported";b.cat="Imported";b.lang="";b.url="";b.cover="";b.source="Your file";out.add(b);}
  return out;
 }
 public static SharedPreferences prefs(Context c){return c.getSharedPreferences("elite",Context.MODE_PRIVATE);}
 public static File booksDir(Context c){File d=new File(c.getFilesDir(),"books");d.mkdirs();return d;}
 public static File bookFile(Context c,Book b){return b.local!=null?new File(b.local):new File(booksDir(c),b.fileName());}
 public static boolean downloaded(Context c,Book b){File f=bookFile(c,b);return f.exists()&&f.length()>1000;}
 public static String t(Context c,String en,String bn){return "bn".equals(prefs(c).getString("appLang","en"))?bn:en;}
 public static void addReadingDay(Context c){
  SharedPreferences sp=prefs(c);Set<String> days=new HashSet<>(sp.getStringSet("days",new HashSet<String>()));
  Calendar cal=Calendar.getInstance();String d=cal.get(Calendar.YEAR)+"-"+cal.get(Calendar.DAY_OF_YEAR);
  days.add(d);sp.edit().putStringSet("days",days).putLong("lastRead",System.currentTimeMillis()).apply();}
 public static String todayKey(){Calendar cal=Calendar.getInstance();
  return cal.get(Calendar.YEAR)+"-"+cal.get(Calendar.DAY_OF_YEAR);}
 public static void addReadingSeconds(Context c,long sec){
  if(sec<=0)return;SharedPreferences sp=prefs(c);
  sp.edit().putLong("readSec_"+todayKey(),sp.getLong("readSec_"+todayKey(),0)+sec)
   .putLong("readSecTotal",sp.getLong("readSecTotal",0)+sec).apply();addReadingDay(c);}
 public static long readingSecondsToday(Context c){return prefs(c).getLong("readSec_"+todayKey(),0);}
 public static long readingSecondsTotal(Context c){return prefs(c).getLong("readSecTotal",0);}
 public static int streak(Context c){
  Set<String> days=prefs(c).getStringSet("days",new HashSet<String>());int s=0;Calendar cal=Calendar.getInstance();
  while(days.contains(cal.get(Calendar.YEAR)+"-"+cal.get(Calendar.DAY_OF_YEAR))){s++;cal.add(Calendar.DAY_OF_YEAR,-1);}return s;}
}
