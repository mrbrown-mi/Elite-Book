package com.elitebook.reader;
import android.content.*;
import java.io.*;
import java.util.*;
public class Store{
 public static final String APP_VERSION="1.0.9";
 public static final String CATALOG_URL="https://raw.githubusercontent.com/mrbrown-mi/Elite-Book/main/catalog.tsv";
 public static final String RELEASE_URL="https://api.github.com/repos/mrbrown-mi/Elite-Book/releases/latest";
 public static final int BUNDLED_CATALOG_VERSION=6;
 /** Legal catalogs may grow large; stream them, never hold several copies. */
 public static final int MAX_CATALOG_BYTES=25000000;
 public static class Book{
  public String id,title,author,cat,lang,format,url,cover,source,local;public long sizeBytes;
  public String fileName(){return id+"."+format;}
 }
 public static String hash(String s){int h=5381;for(int i=0;i<s.length();i++)h=h*33+s.charAt(i);return "b"+Integer.toHexString(h&0x7fffffff)+Integer.toHexString(s.length());}
 static String cleanLine(String raw){
  if(raw==null)return "";
  String line=raw.replace("\uFEFF","").trim();
  return line;
 }
 public static int catalogVersion(String tsv){
  if(tsv==null)return 0;
  try{return catalogVersion(new BufferedReader(new StringReader(tsv)));}catch(Exception e){return 0;}
 }
 public static int catalogVersion(File f){
  if(f==null||!f.exists())return 0;
  try{BufferedReader r=new BufferedReader(new InputStreamReader(new FileInputStream(f),"UTF-8"));
   int v=catalogVersion(r);r.close();return v;}catch(Exception e){return 0;}
 }
 static int catalogVersion(BufferedReader r)throws Exception{
  String raw;int seen=0;
  while((raw=r.readLine())!=null&&seen++<50){
   String line=cleanLine(raw);
   if(line.startsWith("# elite-catalog-version:"))
    try{return Integer.parseInt(line.substring(line.indexOf(':')+1).trim());}catch(Exception e){return 0;}
   if(!line.startsWith("#")&&!line.isEmpty())break;
  }
  return 0;
 }
 static boolean isHeader(String[] p){
  return p.length>=3&&p[0].trim().equalsIgnoreCase("title")
   &&p[1].trim().equalsIgnoreCase("author")&&p[2].trim().equalsIgnoreCase("category");
 }
 /** One catalog row, or null for comment/header/invalid. Rules unchanged:
  *  https link, pdf/epub only, bn/en only. BOM/CRLF tolerant. */
 static Book parseRow(String raw){
  String line=cleanLine(raw);
  if(line.isEmpty()||line.startsWith("#"))return null;
  String[] p=line.split("\t",-1);if(p.length<8||isHeader(p))return null;
  Book b=new Book();b.title=p[0].trim();b.author=p[1].trim();b.cat=p[2].trim();b.lang=p[3].trim();
  b.format=p[4].trim().toLowerCase(Locale.US);b.url=p[5].trim();b.cover=p[6].trim();b.source=p[7].trim();
  if(p.length>8)try{b.sizeBytes=Long.parseLong(p[8].trim());}catch(Exception x){}
  if(b.title.isEmpty()||b.author.isEmpty()||!b.url.startsWith("https://"))return null;
  if(!b.format.equals("pdf")&&!b.format.equals("epub"))return null;
  if(!b.lang.equals("bn")&&!b.lang.equals("en"))return null;
  b.id=hash(b.title+b.author+b.url);return b;
 }
 public static List<Book> parseCatalog(BufferedReader r){
  List<Book> out=new ArrayList<>();
  if(r==null)return out;
  try{String raw;while((raw=r.readLine())!=null){Book b=parseRow(raw);if(b!=null)out.add(b);}}
  catch(Exception e){}
  return out;
 }
 public static List<Book> parseCatalog(String tsv){
  if(tsv==null)return new ArrayList<>();
  return parseCatalog(new BufferedReader(new StringReader(tsv)));
 }
 static int countCatalog(BufferedReader r){
  int n=0;if(r==null)return 0;
  try{String raw;while((raw=r.readLine())!=null)if(parseRow(raw)!=null)n++;}
  catch(Exception e){}
  return n;
 }
 /** Clear validation reason, or null when the catalog may replace the
  *  current one. IDs are hash(title+author+url), so unchanged rows keep
  *  downloads/progress. meta[0]=version, meta[1]=valid book count. */
 static String validateCatalog(BufferedReader r,long bytes,int currentVersion,int[] meta){
  if(bytes<10000)return "catalog too small ("+bytes+" bytes) — download incomplete?";
  if(bytes>MAX_CATALOG_BYTES)return "catalog too large: "+(bytes/1000000)+" MB (limit 25 MB)";
  boolean format=false;int version=0,books=0,bn=0,en=0,skipped=0;
  Set<String> ids=new HashSet<>();
  try{
   String raw;
   while((raw=r.readLine())!=null){
    String line=cleanLine(raw);
    if(line.isEmpty())continue;
    if(line.startsWith("#")){
     if(line.equals("# elite-catalog-format: 1"))format=true;
     else if(line.startsWith("# elite-catalog-version:"))
      try{version=Integer.parseInt(line.substring(line.indexOf(':')+1).trim());}catch(Exception e){}
     continue;
    }
    String[] p=line.split("\t",-1);
    if(isHeader(p))continue;
    Book b=parseRow(raw);
    if(b==null){skipped++;continue;}
    if(!ids.add(b.id))return "duplicate book entry: "+b.title;
    books++;if(b.lang.equals("bn"))bn++;else en++;
   }
  }catch(Exception e){return "catalog could not be read ("+e.getMessage()+")";}
  if(meta!=null&&meta.length>=2){meta[0]=version;meta[1]=books;}
  if(!format)return "missing '# elite-catalog-format: 1' header";
  if(version<=0)return "missing '# elite-catalog-version:' header";
  if(version<=currentVersion)return "catalog v"+version+" is not newer than catalog v"+currentVersion;
  if(books<500)return "only "+books+" valid books (need 500+); rows must be https + pdf/epub + bn/en"
   +(skipped>0?", "+skipped+" rows skipped":"");
  // Never silently drop most of a catalog: a file whose rows mostly use
  // wrong language/format values would show only a small subset of books.
  if(skipped>20&&skipped*100>(books+skipped))
   return "catalog has "+skipped+" invalid rows vs "+books+" valid books — rows must be https + pdf/epub + bn/en; fix the catalog file";
  if(bn<100||en<100)return "need 100+ Bengali and 100+ English books (bn "+bn+", en "+en+")";
  return null;
 }
 public static String catalogError(String tsv,int currentVersion){
  if(tsv==null)return "catalog download empty";
  return validateCatalog(new BufferedReader(new StringReader(tsv)),tsv.length(),currentVersion,null);
 }
 public static String catalogFileError(File f,int currentVersion){
  return catalogFileError(f,currentVersion,null);
 }
 public static String catalogFileError(File f,int currentVersion,int[] meta){
  if(f==null||!f.exists())return "catalog download empty";
  try{BufferedReader r=new BufferedReader(new InputStreamReader(
     new BufferedInputStream(new FileInputStream(f)),"UTF-8"));
   String err=validateCatalog(r,f.length(),currentVersion,meta);r.close();return err;
  }catch(Exception e){return "catalog could not be read ("+e.getMessage()+")";}
 }
 public static boolean validCatalog(String tsv,int currentVersion){
  return catalogError(tsv,currentVersion)==null;
 }
 public static File remoteCatalogFile(Context c){return new File(c.getFilesDir(),"catalog_remote.tsv");}
 public static String readText(File f){
  if(f==null||!f.exists()||f.length()>MAX_CATALOG_BYTES)return null;
  try{BufferedReader r=new BufferedReader(new InputStreamReader(
     new BufferedInputStream(new FileInputStream(f)),"UTF-8"));
   StringBuilder o=new StringBuilder((int)Math.min(f.length(),1<<20));
   char[] buf=new char[16384];int n;
   while((n=r.read(buf))!=-1){o.append(buf,0,n);if(o.length()>MAX_CATALOG_BYTES){r.close();return null;}}
   r.close();
   String s=o.toString();
   return s.startsWith("\uFEFF")?s.substring(1):s;
  }catch(Exception e){return null;}
 }
 public static String bundledCatalog(Context c){
  try{BufferedReader r=new BufferedReader(new InputStreamReader(
     c.getAssets().open("catalog.tsv"),"UTF-8"));
   StringBuilder o=new StringBuilder(1<<20);char[] buf=new char[16384];int n;
   while((n=r.read(buf))!=-1)o.append(buf,0,n);
   r.close();return o.toString();
  }catch(Exception e){return "";}
 }
 public static int currentCatalogVersion(Context c){
  return Math.max(BUNDLED_CATALOG_VERSION,catalogVersion(remoteCatalogFile(c)));
 }
 public static boolean saveRemoteCatalog(Context c,String tsv){
  if(!validCatalog(tsv,currentCatalogVersion(c)))return false;
  try{
   File tmp=new File(c.getFilesDir(),"catalog_remote.tsv.tmp");
   BufferedOutputStream o=new BufferedOutputStream(new FileOutputStream(tmp));
   o.write(tsv.getBytes("UTF-8"));o.close();
   return installRemoteCatalog(c,tmp,catalogVersion(tsv),parseCatalog(tsv).size());
  }catch(Exception e){return false;}
 }
 /** Install an already-downloaded catalog file (streamed, validated). */
 public static boolean saveRemoteCatalogFile(Context c,File downloaded,int version,int count){
  try{
   File tmp=new File(c.getFilesDir(),"catalog_remote.tsv.tmp");
   if(!downloaded.getCanonicalPath().equals(tmp.getCanonicalPath())){
    InputStream in=new BufferedInputStream(new FileInputStream(downloaded));
    OutputStream o=new BufferedOutputStream(new FileOutputStream(tmp));
    byte[] buf=new byte[32768];int n;long total=0;
    while((n=in.read(buf))!=-1){o.write(buf,0,n);total+=n;
     if(total>MAX_CATALOG_BYTES){in.close();o.close();tmp.delete();return false;}}
    in.close();o.close();
   }
   return installRemoteCatalog(c,tmp,version,count);
  }catch(Exception e){return false;}
 }
 static boolean installRemoteCatalog(Context c,File tmp,int version,int count){
  File dest=remoteCatalogFile(c);
  File old=new File(c.getFilesDir(),"catalog_remote.tsv.old");
  if(old.exists())old.delete();
  boolean hadOld=dest.exists();
  if(hadOld&&!dest.renameTo(old))return false;
  if(!tmp.renameTo(dest)){
   if(hadOld)old.renameTo(dest);
   return false;
  }
  if(old.exists())old.delete();
  prefs(c).edit().putInt("catalogVersion",version)
   .putInt("catalogCount",count)
   .putLong("catalogUpdatedAt",System.currentTimeMillis()).apply();
  return true;
 }
 static BufferedReader openCatalog(Context c)throws Exception{
  File cached=remoteCatalogFile(c);
  // Cached remote wins only when newer than bundled; a future app update
  // shipping a newer bundled list is never rolled back. Offline: cache.
  if(cached.exists()&&catalogVersion(cached)>BUNDLED_CATALOG_VERSION){
   BufferedReader r=new BufferedReader(new InputStreamReader(
    new BufferedInputStream(new FileInputStream(cached)),"UTF-8"));
   if(countCatalog(r)>=500){
    r.close();
    return new BufferedReader(new InputStreamReader(
     new BufferedInputStream(new FileInputStream(cached)),"UTF-8"));
   }
   r.close();
  }
  return new BufferedReader(new InputStreamReader(c.getAssets().open("catalog.tsv"),"UTF-8"));
 }
 public static String catalogText(Context c){
  String cached=readText(remoteCatalogFile(c));
  if(cached!=null&&catalogVersion(cached)>BUNDLED_CATALOG_VERSION
      &&parseCatalog(cached).size()>=500)return cached;
  return bundledCatalog(c);
 }
 /** Catalog books only — imported files are not counted. */
 public static int catalogCount(Context c){
  try{BufferedReader r=openCatalog(c);int n=countCatalog(r);r.close();return n;}
  catch(Exception e){return 0;}
 }
 public static List<Book> catalog(Context c){
  List<Book> raw;
  try{BufferedReader r=openCatalog(c);raw=parseCatalog(r);r.close();}
  catch(Exception e){raw=new ArrayList<>();}
  // Same book must not appear twice: dedupe by id and by
  // title+author+language (duplicate editions), keeping a downloaded
  // copy when one of them is already offline.
  List<Book> out=new ArrayList<>();Map<String,Integer> seenAt=new HashMap<>();
  for(Book b:raw){
   String key=(b.title+"|"+b.author+"|"+b.lang).toLowerCase(Locale.US);
   Integer at=seenAt.get(key);if(at==null)at=seenAt.get("id:"+b.id);
   if(at==null){seenAt.put(key,out.size());seenAt.put("id:"+b.id,out.size());out.add(b);}
   else if(!downloaded(c,out.get(at))&&downloaded(c,b))out.set(at,b);
  }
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
