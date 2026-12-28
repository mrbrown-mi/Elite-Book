package com.elitebook.reader;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
public class MainActivity extends Activity{
 static final int BG=0xFFF6F8FC,INK=0xFF111827,MUT=0xFF6B7280,BLUE=0xFF2563EB,GREEN=0xFF059669,LINE=0xFFE5E7EB;
 static final int[] COLORS={0xFF2563EB,0xFF059669,0xFFEA580C,0xFF7C3AED,0xFFDC2626,0xFF0891B2,0xFFDB2777,0xFFD97706};
 List<Store.Book> books; String tab="home",langFilter="all",catFilter="All",query=""; int listLimit=120;
 LinearLayout root,content; ScrollView scroll; View navWrap;
 View navIndicator; OutlineIcon[] navIcons; TextView[] navLabels; int tabAnimToken=0;
 Store.Book detailBook; String prevTab="home"; Map<String,String> sizeCache=new HashMap<>();
 ExecutorService pool=Executors.newFixedThreadPool(4);
 Map<String,Bitmap> coverCache=new HashMap<>();
 static class DL{Store.Book book;volatile boolean paused,cancelled;volatile long done,total;Thread thread;volatile String error;}
 static Map<String,DL> downloads=new LinkedHashMap<>();
 int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
 String t(String en,String bn){return Store.t(this,en,bn);}
 GradientDrawable round(int color,float r){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(r));return g;}
 GradientDrawable roundStroke(int color,float r,int stroke){GradientDrawable g=round(color,r);g.setStroke(dp(1),stroke);return g;}
 TextView tv(String s,float size,int color,boolean bold){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);if(bold)v.setTypeface(Typeface.DEFAULT_BOLD);return v;}
 LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
 LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
 void add(View parent,View v,int w,int h,int l,int t,int r,int b){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w,h);p.setMargins(dp(l),dp(t),dp(r),dp(b));((LinearLayout)parent).addView(v,p);}
 protected void onCreate(Bundle s){super.onCreate(s);
  registerPredictiveBack(); // Textbook v1.0.5: gesture back must not exit
  books=Store.catalog(this);build();checkForUpdates(false);}
 protected void onResume(){super.onResume();if(content!=null)show();}
 void build(){
  root=col();root.setBackgroundColor(BG);
  scroll=new ScrollView(this);content=col();content.setPadding(dp(16),dp(14),dp(16),dp(24));
  scroll.addView(content);
  root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  navWrap=bottomNav();
  root.addView(navWrap,new LinearLayout.LayoutParams(-1,dp(88)));
  // v1.0.4 nav perfect bottom: gesture/3-button inset applied once, to
  // the nav wrap only (root bottom padding double-lifted the pill).
  root.setOnApplyWindowInsetsListener((v,in)->{
   int top=Math.max(0,Math.min(in.getSystemWindowInsetTop(),dp(80)));
   int bot=Math.max(0,Math.min(in.getSystemWindowInsetBottom(),dp(64)));
   v.setPadding(0,top,0,0);
   int bottomPad=bot+dp(10);
   navWrap.setPadding(dp(14),dp(8),dp(14),bottomPad);
   LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)navWrap.getLayoutParams();
   lp.height=dp(68)+dp(8)+bottomPad;navWrap.setLayoutParams(lp);
   return in;});
  root.requestApplyInsets();
  setContentView(root);show();
 }
 void show(){
  content.removeAllViews();updateNavStates(true);
  if(tab.equals("details")&&detailBook!=null)details();
  else if(tab.equals("home"))home();else if(tab.equals("library"))library();
  else if(tab.equals("bookmarks"))bookmarks();else if(tab.equals("downloads"))downloadsTab();else profile();
 }
 /** Textbook back: details -> previous tab; any tab -> Home; only
  *  Home exits. Dialogs/sheets own their window, so back closes them
  *  first. Root cause of exit bug: targetSdk 36 predictive back on
  *  Android 13+ bypasses onBackPressed unless callback registered. */
 boolean handleBack(){
  if(tab.equals("details")){tab=prevTab;show();scroll.scrollTo(0,0);return true;}
  if(!tab.equals("home")){selectTab("home");return true;}
  return false;
 }
 public void onBackPressed(){if(!handleBack())super.onBackPressed();}
 void registerPredictiveBack(){
  if(Build.VERSION.SDK_INT>=33){
   getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
    ()->{if(!handleBack())finish();});}
 }
 // v1.0.1 floating pill nav exactly as Textbook: white pill, soft layered
 // shadow (no elevation grey box), outline icons, grey unselected, blue
 // selected inside light-blue pill sliding between tabs.
 View bottomNav(){
  FrameLayout wrap=new FrameLayout(this);wrap.setPadding(dp(14),dp(8),dp(14),dp(14));
  FrameLayout bar=new FrameLayout(this);
  GradientDrawable shadow=round(0x1F111827,34);GradientDrawable pillBg=round(0xFFFFFFFF,34);
  LayerDrawable layers=new LayerDrawable(new Drawable[]{shadow,pillBg});
  layers.setLayerInset(0,dp(2),dp(4),dp(2),0);layers.setLayerInset(1,0,0,0,dp(4));
  bar.setBackground(layers);
  navIndicator=new View(this);navIndicator.setBackground(round(0xFFDBEAFE,28));
  FrameLayout.LayoutParams ip=new FrameLayout.LayoutParams(dp(56),dp(56));
  ip.gravity=Gravity.CENTER_VERTICAL|Gravity.START;ip.leftMargin=dp(6);
  bar.addView(navIndicator,ip);
  LinearLayout nav=row();nav.setPadding(dp(6),dp(4),dp(6),dp(4));
  String[][] items={{"home","home",t("Home","হোম")},{"library","library",t("Library","লাইব্রেরি")},
   {"bookmarks","bookmark",t("Bookmarks","বুকমার্ক")},{"downloads","download",t("Downloads","ডাউনলোড")},
   {"profile","profile",t("Profile","প্রোফাইল")}};
  navIcons=new OutlineIcon[5];navLabels=new TextView[5];
  for(int i=0;i<5;i++){
   final String k=items[i][0];boolean sel=tab.equals(k);
   LinearLayout cell=col();cell.setGravity(Gravity.CENTER);cell.setPadding(dp(1),dp(3),dp(1),dp(3));
   OutlineIcon ic=new OutlineIcon(this,items[i][1],sel?BLUE:MUT);ic.setFilled(sel&&k.equals("bookmark"));
   navIcons[i]=ic;
   TextView lb=tv(items[i][2],11,sel?BLUE:MUT,sel);lb.setGravity(Gravity.CENTER);lb.setSingleLine(true);
   lb.setEllipsize(TextUtils.TruncateAt.END);
   try{lb.setAutoSizeTextTypeUniformWithConfiguration(8,11,1,android.util.TypedValue.COMPLEX_UNIT_SP);}catch(Throwable ignored){}
   navLabels[i]=lb;
   cell.addView(ic,new LinearLayout.LayoutParams(dp(26),dp(26)));
   cell.addView(lb,new LinearLayout.LayoutParams(-1,-2));
   cell.setContentDescription(items[i][2]);
   cell.setOnClickListener(v->selectTab(k));
   nav.addView(cell,new LinearLayout.LayoutParams(0,-1,1));
  }
  bar.addView(nav,new FrameLayout.LayoutParams(-1,-1));
  wrap.addView(bar,new FrameLayout.LayoutParams(-1,dp(68)));
  bar.post(()->positionNavIndicator(tabIndex(tab),false));
  return wrap;
 }
 int tabIndex(String k){String[] ks={"home","library","bookmarks","downloads","profile"};
  for(int i=0;i<5;i++)if(ks[i].equals(k))return i;return tabIndex(prevTab);}
 void positionNavIndicator(int idx,boolean animate){
  if(navIndicator==null||navIndicator.getParent()==null)return;
  View bar=(View)navIndicator.getParent();int w=bar.getWidth();
  if(w<=0){bar.post(()->positionNavIndicator(idx,animate));return;}
  int cell=(w-dp(12))/5;int pillW=Math.max(dp(48),cell-dp(4));
  FrameLayout.LayoutParams ip=(FrameLayout.LayoutParams)navIndicator.getLayoutParams();
  if(ip.width!=pillW){ip.width=pillW;navIndicator.setLayoutParams(ip);}
  float target=dp(6)+idx*cell+(cell-pillW)/2f-ip.leftMargin;
  navIndicator.animate().cancel();
  if(!animate){navIndicator.setTranslationX(target);return;}
  navIndicator.animate().translationX(target).setDuration(320).setInterpolator(new DecelerateInterpolator()).start();
 }
 void updateNavStates(boolean position){
  if(navIcons==null)return;int sel=tabIndex(tab);
  String[] ks={"home","library","bookmarks","downloads","profile"};
  for(int i=0;i<5;i++){boolean on=i==sel;
   navIcons[i].setColor(on?BLUE:MUT);navIcons[i].setFilled(on&&ks[i].equals("bookmark"));
   navLabels[i].setTextColor(on?BLUE:MUT);
   navLabels[i].setTypeface(on?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);}
  if(position)positionNavIndicator(sel,false);
 }
 void selectTab(String k){
  if(k.equals(tab)){show();return;}
  int dir=tabIndex(k)>tabIndex(tab)?1:-1;tab=k;
  positionNavIndicator(tabIndex(k),true);
  if(navIcons!=null){int sel=tabIndex(k);
   for(int i=0;i<5;i++){navIcons[i].setScaleX(i==sel?0.85f:1f);navIcons[i].setScaleY(i==sel?0.85f:1f);
    navIcons[i].animate().scaleX(1f).scaleY(1f).setDuration(320).start();}}
  updateNavStates(false);positionNavIndicator(tabIndex(k),true);
  final int token=++tabAnimToken;
  // slide first, rebuild content a beat later so animation is seen
  content.postDelayed(()->{if(token!=tabAnimToken)return;show();
   scroll.setAlpha(0f);scroll.setTranslationX(dir*dp(28));
   scroll.animate().alpha(1f).translationX(0f).setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
   scroll.scrollTo(0,0);},70);
 }
 void openDetails(Store.Book b){if(!tab.equals("details"))prevTab=tab;detailBook=b;tab="details";show();scroll.scrollTo(0,0);}
 void header(String title,String sub){
  LinearLayout h=row();
  LinearLayout iconWrap=new LinearLayout(this);iconWrap.setGravity(Gravity.CENTER);
  iconWrap.setBackground(round(0xFFEFF6FF,14));
  iconWrap.addView(new OutlineIcon(this,"book",BLUE),new LinearLayout.LayoutParams(dp(30),dp(30)));
  add(h,iconWrap,dp(52),dp(52),0,0,10,0);
  LinearLayout c=col();c.addView(tv(title,24,INK,true));c.addView(tv(sub,13,MUT,false));
  h.addView(c,new LinearLayout.LayoutParams(0,-2,1));
  add(content,h,-1,-2,0,2,0,12);
 }
 void home(){
  header("Elite Book",t("Bengali + English • No ads","বাংলা + English • বিজ্ঞাপন নেই"));
  // continue reading
  String lastId=Store.prefs(this).getString("lastBook","");
  for(Store.Book b:books)if(b.id.equals(lastId)&&Store.downloaded(this,b)){
   LinearLayout card=col();card.setBackground(round(0xFFEFF6FF,18));card.setPadding(dp(14),dp(12),dp(14),dp(12));
   card.addView(tv(t("Continue reading","পড়া চালিয়ে যান"),13,BLUE,true));
   card.addView(tv(b.title,17,INK,true));card.addView(tv(b.author,13,MUT,false));
   int cprog=Store.prefs(this).getInt("prog_"+b.id,0);
   String where=b.format.equals("pdf")
    ?t("Page ","পৃষ্ঠা ")+(Store.prefs(this).getInt("page_"+b.id,0)+1)
    :t("Chapter ","অধ্যায় ")+(Store.prefs(this).getInt("chap_"+b.id,0)+1);
   card.addView(tv(where+(cprog>0?" • "+cprog+"%":""),12,0xFFD97706,true));
   card.setOnClickListener(v->open(b));add(content,card,-1,-2,0,0,0,12);break;}
  EditText search=new EditText(this);search.setHint(t("Search title or author…","বই বা লেখক খুঁজুন…"));search.setText(query);
  search.setBackground(roundStroke(0xFFFFFFFF,16,LINE));search.setPadding(dp(14),dp(10),dp(14),dp(10));search.setSingleLine(true);
  search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){query=s.toString();listLimit=120;renderList();}public void afterTextChanged(Editable e){}});
  add(content,search,-1,-2,0,0,0,10);
  // language chips
  LinearLayout lc=row();
  String[][] langs={{"all",t("All","সব")},{"bn","বাংলা"},{"en","English"}};
  for(String[] l:langs){TextView chip=chip(l[1],langFilter.equals(l[0]));final String k=l[0];
   chip.setOnClickListener(v->{langFilter=k;listLimit=120;show();});add(lc,chip,-2,-2,0,0,8,0);}
  add(content,lc,-1,-2,0,0,0,8);
  // category chips scroll
  HorizontalScrollView hs=new HorizontalScrollView(this);hs.setHorizontalScrollBarEnabled(false);
  LinearLayout cc=row();LinkedHashSet<String> cats=new LinkedHashSet<>();cats.add("All");
  for(Store.Book b:books)cats.add(b.cat);
  for(String c:cats){TextView chip=chip(catBn(c),catFilter.equals(c));chip.setOnClickListener(v->{catFilter=c;listLimit=120;show();});add(cc,chip,-2,-2,0,0,8,0);}
  hs.addView(cc);add(content,hs,-1,-2,0,0,0,12);
  LinearLayout list=col();list.setTag("list");add(content,list,-1,-2,0,0,0,0);
  renderList();
 }
 String catBn(String c){
  if(!"bn".equals(Store.prefs(this).getString("appLang","en")))return c;
  Map<String,String>m=new HashMap<>();m.put("All","সব");m.put("Novel","উপন্যাস");m.put("Story","গল্প");m.put("Poetry","কবিতা");m.put("Islamic","ইসলামিক");m.put("History","ইতিহাস");m.put("Biography","জীবনী");m.put("Science","বিজ্ঞান");m.put("Self-Help","আত্মউন্নয়ন");m.put("Thriller","থ্রিলার");m.put("Children","শিশু");m.put("Literature","সাহিত্য");m.put("Essay","প্রবন্ধ");m.put("Drama","নাটক");m.put("Imported","আমদানি");
  return m.containsKey(c)?m.get(c):c;}
 TextView chip(String s,boolean sel){TextView v=tv(s,13,sel?0xFFFFFFFF:INK,sel);v.setPadding(dp(14),dp(7),dp(14),dp(7));
  v.setBackground(sel?round(BLUE,20):roundStroke(0xFFFFFFFF,20,LINE));v.setSingleLine(true);return v;}
 LinearLayout listView(){return (LinearLayout)content.findViewWithTag("list");}
 void renderList(){
  LinearLayout list=listView();if(list==null)return;list.removeAllViews();
  int shown=0,total=0;
  for(Store.Book b:books){
   if(!langFilter.equals("all")&&!b.lang.equals(langFilter))continue;
   if(!catFilter.equals("All")&&!b.cat.equals(catFilter))continue;
   if(!query.isEmpty()&&!(b.title+" "+b.author).toLowerCase().contains(query.toLowerCase()))continue;
   total++;
   if(shown<listLimit){list.addView(bookCard(b));shown++;}
  }
  if(shown==0)list.addView(tv(t("No books found","কোনো বই পাওয়া যায়নি"),15,MUT,false));
  else{
   list.addView(tv(t("Showing "+shown+" of "+total+" books","দেখানো হচ্ছে "+shown+" / "+total+"টি বই"),12,MUT,false));
   if(shown<total){
    Button more=new Button(this);more.setAllCaps(false);more.setTextSize(14);
    more.setText(t("Load more books","আরো বই দেখুন"));
    more.setBackground(round(BLUE,14));more.setTextColor(0xFFFFFFFF);
    LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-1,dp(50));mp.setMargins(0,dp(10),0,dp(16));
    more.setLayoutParams(mp);
    more.setOnClickListener(v->{listLimit+=120;renderList();});
    list.addView(more);
   }
  }
 }
 View bookCard(Store.Book b){
  LinearLayout card=row();card.setBackground(round(0xFFFFFFFF,18));card.setPadding(dp(12),dp(12),dp(12),dp(12));card.setElevation(dp(1));
  LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.setMargins(0,0,0,dp(10));card.setLayoutParams(cp);
  ImageView cover=new ImageView(this);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
  int col=COLORS[Math.abs(b.title.hashCode())%COLORS.length];cover.setBackground(round(col,10));
  add(card,cover,dp(62),dp(88),0,0,12,0);loadCover(b,cover);
  LinearLayout c=col();
  TextView title=tv(b.title,16,INK,true);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);c.addView(title);
  c.addView(tv(b.author,13,MUT,false));
  String meta=catBn(b.cat)+" • "+(b.lang.equals("bn")?"বাংলা":b.lang.equals("en")?"English":"")+" • "+b.format.toUpperCase()+" • "+b.source;
  TextView mt=tv(meta,11,MUT,false);mt.setSingleLine(true);mt.setEllipsize(TextUtils.TruncateAt.END);c.addView(mt);
  int prog=Store.prefs(this).getInt("prog_"+b.id,0);
  if(prog>0)c.addView(tv("⭐ "+prog+"% "+t("read","পড়া"),12,0xFFD97706,true));
  card.addView(c,new LinearLayout.LayoutParams(0,-2,1));
  Button btn=new Button(this);btn.setAllCaps(false);btn.setTextSize(13);
  DL dl=downloads.get(b.id);
  if(Store.downloaded(this,b)){btn.setText(t("Read","পড়ুন"));btn.setBackground(round(BLUE,14));btn.setTextColor(0xFFFFFFFF);btn.setOnClickListener(v->open(b));}
  else if(dl!=null){btn.setText(dl.paused?t("Resume","চালান"):pct(dl)+"%");btn.setBackground(round(0xFFFEF3C7,14));btn.setTextColor(INK);
   btn.setOnClickListener(v->{tab="downloads";show();});}
  else{btn.setText(t("Download","ডাউনলোড"));btn.setBackground(round(GREEN,14));btn.setTextColor(0xFFFFFFFF);btn.setOnClickListener(v->startDownload(b));}
  add(card,btn,-2,-2,8,0,0,0);
  card.setOnClickListener(v->{if(Store.downloaded(this,b))open(b);else openDetails(b);});
  card.setOnLongClickListener(v->{bookOptions(b);return true;});
  return card;
 }
 int pct(DL d){return d.total>0?(int)(d.done*100/d.total):0;}
 void loadCover(Store.Book b,ImageView iv){
  if(b.cover==null||b.cover.isEmpty())return;
  Bitmap bm=coverCache.get(b.id);if(bm!=null){iv.setImageBitmap(bm);return;}
  pool.submit(()->{try{
   HttpURLConnection con=(HttpURLConnection)new URL(b.cover).openConnection();con.setConnectTimeout(10000);con.setReadTimeout(15000);
   con.setRequestProperty("User-Agent","EliteBook/1.0");
   Bitmap bmp=BitmapFactory.decodeStream(con.getInputStream());
   if(bmp!=null){coverCache.put(b.id,bmp);runOnUiThread(()->iv.setImageBitmap(bmp));}
  }catch(Exception e){}});
 }
 void bookOptions(Store.Book b){
  List<String> opts=new ArrayList<>();
  if(Store.downloaded(this,b)){opts.add(t("Read","পড়ুন"));opts.add(t("Delete download","ডাউনলোড মুছুন"));}
  else opts.add(t("Download","ডাউনলোড"));
  opts.add(t("Details","বিস্তারিত"));
  new AlertDialog.Builder(this).setTitle(b.title).setItems(opts.toArray(new String[0]),(d,w)->{
   String o=opts.get(w);
   if(o.equals(t("Read","পড়ুন")))open(b);
   else if(o.equals(t("Download","ডাউনলোড")))startDownload(b);
   else if(o.equals(t("Delete download","ডাউনলোড মুছুন"))){
    new AlertDialog.Builder(this).setTitle(t("Delete this book?","বইটি মুছবেন?")).setMessage(b.title)
     .setPositiveButton(t("Delete","মুছুন"),(x,y)->{Store.bookFile(this,b).delete();
      if(b.local!=null){Set<String>imp=new HashSet<>(Store.prefs(this).getStringSet("imported",new HashSet<String>()));
       imp.removeIf(s->s.startsWith(b.id+"|"));Store.prefs(this).edit().putStringSet("imported",imp).apply();books=Store.catalog(this);}
      show();}).setNegativeButton(t("Cancel","বাতিল"),null).show();}
   else openDetails(b);
  }).show();
 }
 void open(Store.Book b){
  Store.prefs(this).edit().putString("lastBook",b.id).apply();Store.addReadingDay(this);
  Intent i=new Intent(this,ReaderActivity.class);
  i.putExtra("id",b.id);i.putExtra("title",b.title);i.putExtra("author",b.author);i.putExtra("format",b.format);
  i.putExtra("path",Store.bookFile(this,b).getAbsolutePath());
  startActivity(i);
 }

 // ---- book details / about (v1.0.1: tap not-downloaded book) ----
 String langName(Store.Book b){return b.lang.equals("bn")?"বাংলা":b.lang.equals("en")?"English":t("Imported","আমদানি");}
 String aboutText(Store.Book b){
  String srcNote;
  if(b.source.equals("Wikisource"))srcNote=t("Free public-domain Bengali edition from Wikisource.","উইকিসংকলনের ফ্রি পাবলিক-ডোমেইন বাংলা সংস্করণ।");
  else if(b.source.equals("Project Gutenberg"))srcNote=t("Free public-domain edition from Project Gutenberg.","Project Gutenberg-এর ফ্রি পাবলিক-ডোমেইন সংস্করণ।");
  else if(b.source.equals("IslamHouse"))srcNote=t("Free-distribution Islamic book from IslamHouse, shared as published.","IslamHouse-এর ফ্রি বিতরণের ইসলামিক বই, প্রকাশিত রূপেই দেওয়া।");
  else if(b.source.equals("Google Drive"))srcNote=t("Public-domain Bengali edition, file hosted on Google Drive.","পাবলিক-ডোমেইন বাংলা সংস্করণ, ফাইল Google Drive-এ রাখা।");
  else srcNote=t("Your imported file, stored only on this phone.","আপনার আমদানি করা ফাইল, শুধু এই ফোনেই থাকে।");
  return t("“"+b.title+"” by "+b.author+" — "+catBn(b.cat)+", "+langName(b)+". ",
           "“"+b.title+"” — "+b.author+", "+catBn(b.cat)+", "+langName(b)+"। ")
   +srcNote+" "+t("Download once, then read offline with bookmarks and highlights.",
                   "একবার ডাউনলোড করুন, তারপর বুকমার্ক ও হাইলাইটসহ অফলাইনে পড়ুন।");
 }
 void metaRow(LinearLayout parent,String label,String value){
  LinearLayout r=row();r.setPadding(0,dp(7),0,dp(7));
  TextView l=tv(label,13,MUT,true);add(r,l,dp(110),-2,0,0,8,0);
  TextView v=tv(value,14,INK,false);r.addView(v,new LinearLayout.LayoutParams(0,-2,1));
  parent.addView(r);
  View line=new View(this);line.setBackgroundColor(LINE);parent.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
 }
 void details(){
  Store.Book b=detailBook;
  LinearLayout top=row();
  LinearLayout back=new LinearLayout(this);back.setGravity(Gravity.CENTER);
  back.addView(new OutlineIcon(this,"back",BLUE),new LinearLayout.LayoutParams(dp(26),dp(26)));
  back.setContentDescription(t("Back","ফিরুন"));
  back.setOnClickListener(v->{tab=prevTab;show();});
  add(top,back,dp(46),dp(46),0,0,4,0);
  top.addView(tv(t("Book details","বইয়ের বিবরণ"),20,INK,true),new LinearLayout.LayoutParams(0,-2,1));
  add(content,top,-1,-2,0,0,0,12);
  LinearLayout card=col();card.setBackground(round(0xFFFFFFFF,20));card.setPadding(dp(18),dp(18),dp(18),dp(18));
  ImageView cover=new ImageView(this);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
  int col=COLORS[Math.abs(b.title.hashCode())%COLORS.length];cover.setBackground(round(col,14));
  LinearLayout.LayoutParams covp=new LinearLayout.LayoutParams(dp(150),dp(212));covp.gravity=Gravity.CENTER_HORIZONTAL;
  card.addView(cover,covp);loadCover(b,cover);
  TextView title=tv(b.title,22,INK,true);title.setGravity(Gravity.CENTER);title.setPadding(0,dp(14),0,dp(4));card.addView(title);
  TextView author=tv(b.author,15,MUT,false);author.setGravity(Gravity.CENTER);card.addView(author);
  LinearLayout chips=row();chips.setGravity(Gravity.CENTER);chips.setPadding(0,dp(12),0,dp(6));
  add(chips,chip(catBn(b.cat),true),-2,-2,0,0,8,0);
  add(chips,chip(langName(b),false),-2,-2,0,0,8,0);
  add(chips,chip(b.format.toUpperCase(),false),-2,-2,0,0,0,0);
  card.addView(chips);
  add(content,card,-1,-2,0,0,0,12);
  LinearLayout about=col();about.setBackground(round(0xFFFFFFFF,20));about.setPadding(dp(18),dp(14),dp(18),dp(14));
  about.addView(tv(t("About this book","এই বই সম্পর্কে"),17,INK,true));
  TextView ab=tv(aboutText(b),14,0xFF374151,false);ab.setLineSpacing(0,1.35f);ab.setPadding(0,dp(8),0,dp(8));about.addView(ab);
  metaRow(about,t("Author","লেখক"),b.author);
  metaRow(about,t("Category","বিভাগ"),catBn(b.cat));
  metaRow(about,t("Language","ভাষা"),langName(b));
  metaRow(about,t("Format","ফরম্যাট"),b.format.toUpperCase());
  String sizeVal=sizeCache.get(b.id);
  if(b.sizeBytes>0)sizeVal=mb(b.sizeBytes);
  if(Store.downloaded(this,b))sizeVal=mb(Store.bookFile(this,b).length());
  metaRow(about,t("Size","আকার"),sizeVal!=null?sizeVal:t("Checking…","দেখা হচ্ছে…"));
  metaRow(about,t("Source","উৎস"),b.source);
  if(b.sizeBytes>20L*1048576&&!Store.downloaded(this,b))
   metaRow(about,t("Large file","বড় ফাইল"),t("Over 20 MB — Wi-Fi recommended.","২০ MB-এর বেশি — Wi-Fi ভালো হবে।"));
  int prog=Store.prefs(this).getInt("prog_"+b.id,0);
  if(prog>0)metaRow(about,t("Progress","অগ্রগতি"),prog+"% "+t("read","পড়া"));
  add(content,about,-1,-2,0,0,0,12);
  if(sizeVal==null&&b.url!=null&&!b.url.isEmpty())fetchSize(b);
  DL dl=downloads.get(b.id);
  if(Store.downloaded(this,b)){
   Button read=new Button(this);read.setAllCaps(false);read.setTextSize(16);
   read.setText(t("Read now","এখনই পড়ুন"));read.setBackground(round(BLUE,16));read.setTextColor(0xFFFFFFFF);
   read.setOnClickListener(v->open(b));add(content,read,-1,dp(54),0,0,0,10);
  }else if(dl!=null){
   LinearLayout dc=col();dc.setBackground(round(0xFFFFFFFF,20));dc.setPadding(dp(16),dp(14),dp(16),dp(14));
   dc.addView(tv((dl.paused?t("Paused","থেমে আছে"):t("Downloading","ডাউনলোড হচ্ছে"))+" • "+pct(dl)+"% • "+mb(dl.done)+(dl.total>0?" / "+mb(dl.total):""),14,INK,true));
   if(dl.error!=null)dc.addView(tv(dl.error,13,0xFFDC2626,false));
   ProgressBar pb=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);pb.setMax(100);pb.setProgress(pct(dl));
   add(dc,pb,-1,-2,0,10,0,10);
   LinearLayout btns=row();
   Button pause=new Button(this);pause.setAllCaps(false);pause.setTextSize(15);
   pause.setText(dl.paused?t("▶ Resume","▶ চালান"):t("⏸ Pause","⏸ থামান"));
   pause.setBackground(round(BLUE,14));pause.setTextColor(0xFFFFFFFF);
   pause.setOnClickListener(v->{dl.paused=!dl.paused;show();});
   Button cancel=new Button(this);cancel.setAllCaps(false);cancel.setTextSize(15);
   cancel.setText(t("✕ Cancel","✕ বাতিল"));cancel.setBackground(round(0xFFFEE2E2,14));cancel.setTextColor(0xFFDC2626);
   cancel.setOnClickListener(v->{dl.cancelled=true;dl.paused=false;downloads.remove(b.id);show();});
   add(btns,pause,0,dp(50),0,0,10,0);btns.getChildAt(0).setLayoutParams(new LinearLayout.LayoutParams(0,dp(50),1));
   LinearLayout.LayoutParams cp2=new LinearLayout.LayoutParams(0,dp(50),1);btns.addView(cancel,cp2);
   dc.addView(btns);add(content,dc,-1,-2,0,0,0,10);
  }else{
   Button dlBtn=new Button(this);dlBtn.setAllCaps(false);dlBtn.setTextSize(16);
   dlBtn.setText(t("Download book","বই ডাউনলোড করুন"));dlBtn.setBackground(round(GREEN,16));dlBtn.setTextColor(0xFFFFFFFF);
   dlBtn.setOnClickListener(v->startDownload(b));add(content,dlBtn,-1,dp(54),0,0,0,10);
  }
 }
 void fetchSize(Store.Book b){
  if(b.sizeBytes>0){sizeCache.put(b.id,mb(b.sizeBytes));return;}
  if(sizeCache.containsKey(b.id+"-ing"))return;sizeCache.put(b.id+"-ing","1");
  pool.submit(()->{String val=null;
   try{HttpURLConnection con=(HttpURLConnection)new URL(b.url).openConnection();
    con.setConnectTimeout(10000);con.setReadTimeout(15000);
    con.setRequestProperty("User-Agent","EliteBook/1.0");
    con.setRequestProperty("Range","bytes=0-0");
    int code=con.getResponseCode();long len=-1;
    String cr=con.getHeaderField("Content-Range");
    if(cr!=null&&cr.contains("/"))try{len=Long.parseLong(cr.substring(cr.indexOf('/')+1).trim());}catch(Exception x){}
    if(len<=0&&code==200)len=con.getContentLengthLong();
    con.disconnect();
    if(len>0)val=mb(len);}catch(Exception e){}
   sizeCache.put(b.id,val!=null?val:t("Shown while downloading","ডাউনলোডের সময় দেখাবে"));
   sizeCache.remove(b.id+"-ing");
   runOnUiThread(()->{if(tab.equals("details")&&detailBook!=null&&detailBook.id.equals(b.id))show();});});
 }
 // ---- downloads ----
 void startDownload(Store.Book b){
  if(downloads.containsKey(b.id))return;
  if(b.sizeBytes>20L*1048576&&!Store.downloaded(this,b)){
   new AlertDialog.Builder(this).setTitle(t("Large file","বড় ফাইল"))
    .setMessage(t("This book is "+mb(b.sizeBytes)+". Download on Wi-Fi if you can. Continue?",
                  "এই বই "+mb(b.sizeBytes)+"। পারলে Wi-Fi-তে ডাউনলোড করুন। চালিয়ে যাবেন?"))
    .setPositiveButton(t("Download","ডাউনলোড"),(d,w)->startDownloadNow(b))
    .setNegativeButton(t("Cancel","বাতিল"),null).show();return;}
  startDownloadNow(b);}
 void startDownloadNow(Store.Book b){
  if(downloads.containsKey(b.id))return;
  DL dl=new DL();dl.book=b;downloads.put(b.id,dl);
  Toast.makeText(this,t("Downloading ","ডাউনলোড হচ্ছে ")+b.title,Toast.LENGTH_SHORT).show();show();
  dl.thread=new Thread(()->downloadLoop(dl));dl.thread.start();
 }
 // v1.0.5 Drive handling: confirm page / quota HTML must never be saved
 // as the book; a bad .part is deleted so Resume starts clean instead of
 // appending to HTML/corrupt bytes forever.
 String driveConfirmUrl(String html){
  java.util.regex.Matcher m=java.util.regex.Pattern
   .compile("href=\"([^\"]*confirm=[^\"]*)\"").matcher(html);
  if(m.find())return m.group(1).replace("&amp;","&");
  m=java.util.regex.Pattern.compile("confirm=([0-9A-Za-z_-]+)").matcher(html);
  return null;}
 void downloadLoop(DL dl){
  Store.Book b=dl.book;File part=new File(Store.booksDir(this),b.fileName()+".part");
  String url=b.url;boolean confirmRetried=false;
  try{
   while(!dl.cancelled){
    if(dl.paused){Thread.sleep(400);continue;}
    long have=part.exists()?part.length():0;
    HttpURLConnection con=(HttpURLConnection)new URL(url).openConnection();
    con.setConnectTimeout(20000);con.setReadTimeout(30000);con.setRequestProperty("User-Agent","EliteBook/1.0");
    if(have>0)con.setRequestProperty("Range","bytes="+have+"-");
    int code=con.getResponseCode();
    if(code==403||code==429||code==503){
     con.disconnect();
     throw new IOException(t("Source busy or daily limit reached. Tap Resume later.",
                             "উৎস ব্যস্ত বা দৈনিক সীমা শেষ। পরে Resume চাপুন।"));}
    if(code!=200&&code!=206)throw new IOException("HTTP "+code);
    String ctype=con.getContentType();if(ctype==null)ctype="";
    InputStream in=con.getInputStream();
    if(ctype.contains("text/html")){
     // Drive virus-scan confirm page or quota page, not the book.
     ByteArrayOutputStream hb=new ByteArrayOutputStream();byte[] hb2=new byte[8192];int hn;
     while((hn=in.read(hb2))!=-1&&hb.size()<262144)hb.write(hb2,0,hn);
     in.close();con.disconnect();
     String html=new String(hb.toByteArray(),"UTF-8");
     String next=driveConfirmUrl(html);
     if(next!=null&&!confirmRetried){confirmRetried=true;
      url=next.startsWith("http")?next:"https://drive.usercontent.google.com"+next;
      if(part.exists())part.delete();continue;}
     if(part.exists())part.delete();
     throw new IOException(html.toLowerCase().contains("quota")||html.contains("too many")
      ?t("Drive daily limit reached. Tap Resume later.","Drive-এর দৈনিক সীমা শেষ। পরে Resume চাপুন।")
      :t("Source sent a web page, not the book. Tap Resume later.","উৎস বইয়ের বদলে ওয়েবপেজ পাঠিয়েছে। পরে Resume চাপুন।"));}
    boolean append=(code==206&&have>0);
    long len=con.getContentLengthLong();dl.total=len>0?(append?have+len:len):(b.sizeBytes>0?b.sizeBytes:0);
    dl.done=append?have:0;dl.error=null;
    FileOutputStream out=new FileOutputStream(part,append);
    byte[] buf=new byte[32768];int n;long lastUi=0;boolean firstChunk=!append;
    while((n=in.read(buf))!=-1){
     if(dl.cancelled||dl.paused)break;
     if(firstChunk){firstChunk=false;
      boolean magicOk=b.format.equals("pdf")?(n>=4&&buf[0]=='%'&&buf[1]=='P')
       :b.format.equals("epub")?(n>=2&&buf[0]=='P'&&buf[1]=='K'):true;
      if(!magicOk){out.close();in.close();con.disconnect();
       if(part.exists())part.delete();
       throw new IOException(t("File from source is damaged. Tap Resume to retry.",
                               "উৎসের ফাইল নষ্ট। আবার চেষ্টায় Resume চাপুন।"));}}
     out.write(buf,0,n);dl.done+=n;
     if(System.currentTimeMillis()-lastUi>700){lastUi=System.currentTimeMillis();runOnUiThread(this::refreshDl);}
    }
    out.close();in.close();con.disconnect();
    if(dl.cancelled){downloads.remove(b.id);runOnUiThread(this::show);return;}
    if(dl.paused){runOnUiThread(this::show);continue;}
    // validate; on failure delete .part so Resume cannot append to junk
    try{
     if(part.length()<1000)throw new IOException("too small");
     if(b.format.equals("epub")){java.util.zip.ZipFile z=new java.util.zip.ZipFile(part);z.close();}
     if(b.format.equals("pdf")){FileInputStream f=new FileInputStream(part);byte[] h=new byte[4];f.read(h);f.close();
      if(!(h[0]=='%'&&h[1]=='P'))throw new IOException("bad pdf");}
    }catch(IOException bad){if(part.exists())part.delete();
     throw new IOException(t("Downloaded file was damaged. Tap Resume to retry.",
                             "ডাউনলোড ফাইল নষ্ট হয়েছে। আবার চেষ্টায় Resume চাপুন।"));}
    File dest=Store.bookFile(this,b);if(dest.exists())dest.delete();part.renameTo(dest);
    downloads.remove(b.id);
    runOnUiThread(()->{Toast.makeText(this,t("Downloaded: ","ডাউনলোড হয়েছে: ")+b.title,Toast.LENGTH_SHORT).show();show();});
    return;
   }
  }catch(Exception e){
   dl.paused=true;dl.error=e.getMessage();
   final String msg=dl.error!=null&&!dl.error.isEmpty()?dl.error
    :t("Paused — tap Resume to retry","থেমেছে — আবার চালাতে Resume চাপুন");
   runOnUiThread(()->{Toast.makeText(this,msg,Toast.LENGTH_LONG).show();show();});
   // wait for resume
   new Thread(()->{while(downloads.containsKey(b.id)){if(!dl.paused&&!dl.cancelled){downloadLoop(dl);return;}
    if(dl.cancelled){downloads.remove(b.id);return;}try{Thread.sleep(500);}catch(Exception x){}}}).start();
  }
 }
 void refreshDl(){if(tab.equals("downloads")||tab.equals("home")||tab.equals("details"))show();}
 void downloadsTab(){
  header(t("Downloads","ডাউনলোড"),downloads.size()+" "+t("active","চলছে"));
  if(downloads.isEmpty()){content.addView(tv(t("No active downloads. Tap Download on any book.","কোনো ডাউনলোড চলছে না। বইয়ে ডাউনলোড চাপুন।"),15,MUT,false));return;}
  for(DL dl:new ArrayList<>(downloads.values())){
   LinearLayout card=col();card.setBackground(round(0xFFFFFFFF,18));card.setPadding(dp(14),dp(12),dp(14),dp(12));
   card.addView(tv(dl.book.title,16,INK,true));
   card.addView(tv((dl.paused?t("Paused","থেমে আছে"):t("Downloading","ডাউনলোড হচ্ছে"))+" • "+pct(dl)+"% • "+mb(dl.done)+(dl.total>0?" / "+mb(dl.total):""),13,MUT,false));
   if(dl.error!=null)card.addView(tv(dl.error,13,0xFFDC2626,false));
   ProgressBar pb=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);pb.setMax(100);pb.setProgress(pct(dl));
   add(card,pb,-1,-2,0,8,0,8);
   LinearLayout btns=row();
   Button pause=new Button(this);pause.setAllCaps(false);pause.setText(dl.paused?t("▶ Resume","▶ চালান"):t("⏸ Pause","⏸ থামান"));
   pause.setBackground(round(BLUE,14));pause.setTextColor(0xFFFFFFFF);
   pause.setOnClickListener(v->{dl.paused=!dl.paused;show();});
   Button cancel=new Button(this);cancel.setAllCaps(false);cancel.setText(t("✕ Cancel","✕ বাতিল"));
   cancel.setBackground(round(0xFFFEE2E2,14));cancel.setTextColor(0xFFDC2626);
   cancel.setOnClickListener(v->{dl.cancelled=true;dl.paused=false;downloads.remove(dl.book.id);show();});
   add(btns,pause,-2,-2,0,0,10,0);add(btns,cancel,-2,-2,0,0,0,0);
   card.addView(btns);add(content,card,-1,-2,0,0,0,10);
  }
 }
 String mb(long v){return String.format(Locale.US,"%.1f MB",v/1048576.0);}
 void library(){
  header(t("My Library","আমার লাইব্রেরি"),t("Downloaded + imported books","ডাউনলোড + আমদানি করা বই"));
  Button imp=new Button(this);imp.setAllCaps(false);imp.setText(t("＋ Import PDF / EPUB","＋ PDF / EPUB আমদানি"));
  imp.setBackground(round(GREEN,16));imp.setTextColor(0xFFFFFFFF);imp.setOnClickListener(v->pickFile());
  add(content,imp,-1,-2,0,0,0,12);
  int n=0;for(Store.Book b:books)if(Store.downloaded(this,b)){content.addView(bookCard(b));n++;}
  if(n==0)content.addView(tv(t("No downloaded books yet.","এখনো কোনো বই ডাউনলোড হয়নি।"),15,MUT,false));
 }
 void pickFile(){
  Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);
  i.setType("*/*");i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/pdf","application/epub+zip"});
  startActivityForResult(i,42);
 }
 protected void onActivityResult(int req,int res,Intent data){
  super.onActivityResult(req,res,data);
  if(req!=42||res!=RESULT_OK||data==null||data.getData()==null)return;
  Uri uri=data.getData();
  pool.submit(()->{try{
   String name="Imported book";String mime=getContentResolver().getType(uri);
   android.database.Cursor cur=getContentResolver().query(uri,null,null,null,null);
   if(cur!=null&&cur.moveToFirst()){int idx=cur.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
    if(idx>=0&&cur.getString(idx)!=null)name=cur.getString(idx);cur.close();}
   String fmt=(mime!=null&&mime.contains("pdf"))||name.toLowerCase().endsWith(".pdf")?"pdf":"epub";
   String title=name.replaceAll("(?i)\\.(pdf|epub)$","");
   String id=Store.hash(title+System.currentTimeMillis());
   File dest=new File(Store.booksDir(this),id+"."+fmt);
   InputStream in=getContentResolver().openInputStream(uri);FileOutputStream out=new FileOutputStream(dest);
   byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
   out.close();in.close();
   Set<String>imp=new HashSet<>(Store.prefs(this).getStringSet("imported",new HashSet<String>()));
   imp.add(id+"|"+title.replace("|"," ")+"|"+fmt+"|"+dest.getAbsolutePath());
   Store.prefs(this).edit().putStringSet("imported",imp).apply();
   books=Store.catalog(this);
   runOnUiThread(()->{Toast.makeText(this,t("Imported: ","আমদানি হয়েছে: ")+title,Toast.LENGTH_SHORT).show();tab="library";show();});
  }catch(Exception e){runOnUiThread(()->Toast.makeText(this,"Import failed",Toast.LENGTH_LONG).show());}});
 }
 void bookmarks(){
  header(t("Bookmarks","বুকমার্ক"),t("Saved pages and chapters","সংরক্ষিত পৃষ্ঠা ও অধ্যায়"));
  Set<String> bm=Store.prefs(this).getStringSet("bookmarks",new HashSet<String>());
  if(bm.isEmpty()){content.addView(tv(t("No bookmarks yet. Tap the bookmark icon while reading.","এখনো বুকমার্ক নেই। পড়ার সময় বুকমার্ক আইকন চাপুন।"),15,MUT,false));return;}
  List<String> sorted=new ArrayList<>(bm);Collections.sort(sorted);
  for(String s:sorted){String[] p=s.split("\\|",-1);if(p.length<3)continue;
   Store.Book found=null;for(Store.Book b:books)if(b.id.equals(p[0]))found=b;
   if(found==null)continue;final Store.Book fb=found;
   LinearLayout card=col();card.setBackground(round(0xFFFFFFFF,18));card.setPadding(dp(14),dp(12),dp(14),dp(12));
   card.addView(tv(fb.title,16,INK,true));
   LinearLayout bl=row();add(bl,new OutlineIcon(this,"bookmark",BLUE),dp(18),dp(18),0,0,6,0);
   bl.addView(tv(p[2],13,MUT,false));card.addView(bl);
   card.setOnClickListener(v->open(fb));
   card.setOnLongClickListener(v->{Set<String>nb=new HashSet<>(Store.prefs(this).getStringSet("bookmarks",new HashSet<String>()));
    nb.remove(s);Store.prefs(this).edit().putStringSet("bookmarks",nb).apply();show();return true;});
   add(content,card,-1,-2,0,0,0,10);}
 }
 String fmtDuration(long sec){
  long min=sec/60;
  if(min<1)return t("<1 min","<১ মিনিট");
  if(min<60)return min+t(" min"," মিনিট");
  return (min/60)+t(" h "," ঘণ্টা ")+(min%60)+t(" min"," মিনিট");}
 String fmtBytes(long bytes){
  if(bytes<1024*1024)return Math.max(1,bytes/1024)+" KB";
  if(bytes<1024L*1024*1024)return String.format(Locale.US,"%.1f MB",bytes/1048576.0);
  return String.format(Locale.US,"%.2f GB",bytes/1073741824.0);}
 void sectionTitle(String s){
  TextView v=tv(s,16,INK,true);v.setPadding(dp(2),dp(6),0,dp(10));content.addView(v);}
 LinearLayout statCard(String value,String label,String icon,int color){
  LinearLayout c=col();c.setGravity(Gravity.CENTER);
  c.setBackground(round(0xFFFFFFFF,16));c.setPadding(dp(6),dp(12),dp(6),dp(12));
  add(c,new OutlineIcon(this,icon,color),dp(24),dp(24),0,0,0,4);
  TextView a=tv(value,18,INK,true);a.setGravity(Gravity.CENTER);a.setSingleLine(true);
  try{a.setAutoSizeTextTypeUniformWithConfiguration(11,18,1,android.util.TypedValue.COMPLEX_UNIT_SP);}catch(Throwable ignored){}
  TextView b=tv(label,11,MUT,false);b.setGravity(Gravity.CENTER);b.setSingleLine(true);
  try{b.setAutoSizeTextTypeUniformWithConfiguration(8,11,1,android.util.TypedValue.COMPLEX_UNIT_SP);}catch(Throwable ignored){}
  c.addView(a);c.addView(b);return c;}
 void profile(){
  header(t("Profile","প্রোফাইল"),"Elite Book v"+Store.APP_VERSION);
  int dl=0,finished=0,reading=0;long storage=0;
  for(Store.Book b:books){
   if(Store.downloaded(this,b)){dl++;storage+=Store.bookFile(this,b).length();}
   int prog=Store.prefs(this).getInt("prog_"+b.id,0);
   if(prog>=99)finished++;else if(prog>0)reading++;}
  long todaySec=Store.readingSecondsToday(this),totalSec=Store.readingSecondsTotal(this);
  int goalMin=Store.prefs(this).getInt("dailyGoalMin",20);
  // ---- dashboard ----
  sectionTitle(t("Reading dashboard","পড়ার ড্যাশবোর্ড"));
  LinearLayout stats1=row();
  String[][] st1={{fmtDuration(todaySec),t("Read today","আজ পড়া"),"calendar"},
   {String.valueOf(Store.streak(this)),t("Day streak","দিনের ধারা"),"sun"},
   {fmtDuration(totalSec),t("Total reading","মোট পড়া"),"book"}};
  int[] cols1={BLUE,0xFFD97706,GREEN};
  for(int i=0;i<st1.length;i++){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);
   p.setMargins(i==0?0:dp(4),0,i==2?0:dp(4),0);
   stats1.addView(statCard(st1[i][0],st1[i][1],st1[i][2],cols1[i]),p);}
  add(content,stats1,-1,-2,0,0,0,8);
  LinearLayout stats2=row();
  String[][] st2={{String.valueOf(dl),t("Books offline","অফলাইন বই"),"library"},
   {finished+" / "+reading,t("Finished / reading","শেষ / চলমান"),"bookmark"},
   {fmtBytes(storage),t("Storage used","স্টোরেজ"),"download"}};
  int[] cols2={0xFF7C3AED,0xFFDB2777,0xFF0891B2};
  for(int i=0;i<st2.length;i++){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);
   p.setMargins(i==0?0:dp(4),0,i==2?0:dp(4),0);
   stats2.addView(statCard(st2[i][0],st2[i][1],st2[i][2],cols2[i]),p);}
  add(content,stats2,-1,-2,0,0,0,10);
  // daily goal card with progress, tap to change
  LinearLayout goal=col();goal.setBackground(round(0xFFFFFFFF,16));
  goal.setPadding(dp(16),dp(14),dp(16),dp(14));
  LinearLayout gr=row();
  add(gr,new OutlineIcon(this,"goto",BLUE),dp(24),dp(24),0,0,10,0);
  gr.addView(tv(t("Daily goal","দৈনিক লক্ষ্য"),15,INK,true),new LinearLayout.LayoutParams(0,-2,1));
  gr.addView(tv(fmtDuration(todaySec)+" / "+goalMin+t(" min"," মিনিট"),13,MUT,true));
  goal.addView(gr);
  ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
  bar.setMax(100);bar.setProgress((int)Math.min(100,todaySec*100/Math.max(1,goalMin*60L)));
  LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,dp(10));bp.setMargins(0,dp(10),0,dp(6));
  goal.addView(bar,bp);
  goal.addView(tv(todaySec>=goalMin*60L?t("Goal reached today. Well done!","আজকের লক্ষ্য পূরণ হয়েছে!")
    :t("Tap to change goal","লক্ষ্য বদলাতে চাপুন"),12,MUT,false));
  goal.setOnClickListener(v->{
   String[] opts={"10","20","30","45","60"};
   String[] labels=new String[opts.length];
   for(int i=0;i<opts.length;i++)labels[i]=opts[i]+t(" minutes"," মিনিট");
   new AlertDialog.Builder(this).setTitle(t("Daily goal","দৈনিক লক্ষ্য"))
    .setItems(labels,(d,w)->{Store.prefs(this).edit()
     .putInt("dailyGoalMin",Integer.parseInt(opts[w])).apply();show();}).show();});
  add(content,goal,-1,-2,0,0,0,14);
  // ---- tools ----
  sectionTitle(t("Tools","টুলস"));
  menuRow("download",t("Import PDF / EPUB","PDF / EPUB আমদানি"),v->pickFile());
  menuRow("library",t("My library ("+dl+" offline)","আমার লাইব্রেরি ("+dl+" অফলাইন)"),
   v->{tab="library";show();});
  menuRow("bookmark",t("Bookmarks","বুকমার্ক"),v->{tab="bookmarks";show();});
  menuRow("continuous",t("Reader: continuous scroll ","রিডার: একটানা স্ক্রল ")
   +(Store.prefs(this).getBoolean("continuous",true)?t("ON","চালু"):t("OFF","বন্ধ")),v->{
   boolean cur=Store.prefs(this).getBoolean("continuous",true);
   Store.prefs(this).edit().putBoolean("continuous",!cur).apply();show();});
  menuRow("moon",t("Reader: night mode ","রিডার: নাইট মোড ")
   +(Store.prefs(this).getBoolean("night",false)?t("ON","চালু"):t("OFF","বন্ধ")),v->{
   boolean cur=Store.prefs(this).getBoolean("night",false);
   Store.prefs(this).edit().putBoolean("night",!cur).apply();show();});
  menuRow("globe",t("App language: English → বাংলা","অ্যাপের ভাষা: বাংলা → English"),v->{
   String cur=Store.prefs(this).getString("appLang","en");
   Store.prefs(this).edit().putString("appLang",cur.equals("bn")?"en":"bn").apply();show();});
  menuRow("reset",t("Check for updates","আপডেট দেখুন"),v->checkForUpdates(true));
  menuRow("book",t("Book list: ","বইয়ের তালিকা: ")+Store.catalogCount(this)+t(" books • catalog v","টি বই • ক্যাটালগ v")
   +Store.currentCatalogVersion(this),v->checkForUpdates(true));
  menuRow("info",t("About & sources","সম্পর্কে ও উৎস"),v->new AlertDialog.Builder(this).setTitle("Elite Book")
   .setMessage(t("Free legal library, no ads. Books download from their source and read offline.\n\nSources & attribution:\n• Bengali classics — Wikisource (public domain)\n• English classics — Project Gutenberg\n• Islamic books — IslamHouse free distribution\n• Bengali classics — public-domain editions on Google Drive\n\nImported books stay only on your phone.\n\nBuilt with Muse",
    "ফ্রি আইনি লাইব্রেরি, বিজ্ঞাপন নেই। বই উৎস থেকে ডাউনলোড হয়ে অফলাইনে পড়া যায়।\n\nউৎস:\n• বাংলা ক্লাসিক — উইকিসংকলন\n• English classics — Project Gutenberg\n• ইসলামিক বই — IslamHouse\n• বাংলা ক্লাসিক — Google Drive পাবলিক-ডোমেইন সংস্করণ\n\nBuilt with Muse"))
   .setPositiveButton("OK",null).show());
 }

 // ---- remote catalog + app update (GitHub public) ----
 String httpText(String url)throws Exception{return httpText(url,false);}
 String httpText(String url,boolean fresh)throws Exception{
  // Small text only (release JSON). Catalogs stream to a file instead.
  HttpURLConnection con=openHttp(url,fresh);
  int code=con.getResponseCode();
  if(code!=200){con.disconnect();throw new IOException("HTTP "+code);}
  InputStream in=new BufferedInputStream(con.getInputStream());
  ByteArrayOutputStream o=new ByteArrayOutputStream();
  byte[] buf=new byte[16384];int n;
  while((n=in.read(buf))!=-1){o.write(buf,0,n);
   if(o.size()>2000000){in.close();con.disconnect();throw new IOException("response too large");}}
  in.close();con.disconnect();
  return new String(o.toByteArray(),"UTF-8");
 }
 HttpURLConnection openHttp(String url,boolean fresh)throws Exception{
  // raw.githubusercontent serves Cache-Control: max-age=300; without a
  // cache-bust a manual check minutes after a catalog push reads the old
  // catalog from CDN cache and wrongly reports "up to date" (v1.0.6 bug).
  if(fresh)url=url+(url.contains("?")?"&":"?")+"t="+System.currentTimeMillis();
  HttpURLConnection con=(HttpURLConnection)new URL(url).openConnection();
  con.setUseCaches(false);
  con.setConnectTimeout(15000);con.setReadTimeout(60000);
  if(fresh){con.setRequestProperty("Cache-Control","no-cache");
   con.setRequestProperty("Pragma","no-cache");}
  con.setRequestProperty("User-Agent","EliteBook/"+Store.APP_VERSION);
  con.setRequestProperty("Accept","application/vnd.github+json,text/plain");
  return con;
 }
 /** Stream the catalog to a temp file (25 MB cap) — a large legal list
  *  never sits in memory as several String copies. */
 File downloadCatalog()throws Exception{
  HttpURLConnection con=openHttp(Store.CATALOG_URL,true);
  int code=con.getResponseCode();
  if(code!=200){con.disconnect();throw new IOException("HTTP "+code);}
  long declared=con.getContentLengthLong();
  if(declared>Store.MAX_CATALOG_BYTES){con.disconnect();
   throw new IOException("catalog too large: "+(declared/1000000)+" MB (limit 25 MB)");}
  File tmp=new File(getCacheDir(),"catalog_download.tsv.tmp");
  InputStream in=new BufferedInputStream(con.getInputStream());
  OutputStream o=new BufferedOutputStream(new FileOutputStream(tmp));
  byte[] buf=new byte[32768];int n;long total=0;
  try{
   while((n=in.read(buf))!=-1){o.write(buf,0,n);total+=n;
    if(total>Store.MAX_CATALOG_BYTES)
     throw new IOException("catalog too large: over 25 MB (limit 25 MB)");}
  }catch(Exception e){try{in.close();o.close();}catch(Exception x){}tmp.delete();con.disconnect();throw e;}
  in.close();o.close();con.disconnect();
  return tmp;
 }
 int compareVersion(String a,String b){
  String[] x=a.replaceFirst("^[vV]","").split("[^0-9]+"),y=b.replaceFirst("^[vV]","").split("[^0-9]+");
  for(int i=0;i<Math.max(x.length,y.length);i++){
   int xi=i<x.length&&!x[i].isEmpty()?Integer.parseInt(x[i]):0;
   int yi=i<y.length&&!y[i].isEmpty()?Integer.parseInt(y[i]):0;
   if(xi!=yi)return xi-yi;
  }
  return 0;
 }
 void checkForUpdates(boolean manual){
  long now=System.currentTimeMillis();
  long last=Store.prefs(this).getLong("lastUpdateCheck",0);
  if(!manual&&now-last<3600000L)return;
  Store.prefs(this).edit().putLong("lastUpdateCheck",now).apply();
  if(manual)Toast.makeText(this,t("Checking for updates…","আপডেট দেখা হচ্ছে…"),Toast.LENGTH_SHORT).show();
  pool.submit(()->{
   boolean catalogUpdated=false;int catalogCount=0;String catalogError=null;
   File catalogTmp=null;
   try{
    catalogTmp=downloadCatalog();
    int fetched=Store.catalogVersion(catalogTmp),current=Store.currentCatalogVersion(this);
    if(fetched>current){
     int[] meta=new int[2];
     String err=Store.catalogFileError(catalogTmp,current,meta);
     if(err!=null)catalogError="catalog v"+fetched+": "+err;
     else if(Store.saveRemoteCatalogFile(this,catalogTmp,meta[0],meta[1])){
      catalogUpdated=true;catalogCount=meta[1];}
     else catalogError="catalog v"+fetched+" could not be saved";
    }else if(fetched<current)catalogError="server returned old catalog v"+fetched;
    else if(fetched==0)catalogError="catalog version header missing";
   }catch(Exception e){catalogError=e.getMessage();}
   if(catalogTmp!=null&&catalogTmp.exists())catalogTmp.delete();
   String tag=null,apkUrl=null,releaseError=null;
   try{
    String json=httpText(Store.RELEASE_URL,manual);
    java.util.regex.Matcher m=java.util.regex.Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
    if(m.find())tag=m.group(1);
    m=java.util.regex.Pattern.compile("\"browser_download_url\"\\s*:\\s*\"([^\"]+\\.apk)\"").matcher(json);
    if(m.find())apkUrl=m.group(1).replace("\\/","/");
   }catch(Exception e){releaseError=e.getMessage();}
   final boolean cu=catalogUpdated;final int cc=catalogCount;
   final String ftag=tag,fapk=apkUrl,ce=catalogError,re=releaseError;
   runOnUiThread(()->{
    if(isFinishing())return;
    if(cu){
     books=Store.catalog(this);show();
     new AlertDialog.Builder(this).setTitle(t("Book list updated","বইয়ের তালিকা আপডেট হয়েছে"))
      .setMessage(t("Catalog v"+Store.currentCatalogVersion(this)+" • "+cc+" books. Downloads and progress are kept.",
                    "ক্যাটালগ v"+Store.currentCatalogVersion(this)+" • "+cc+"টি বই। ডাউনলোড ও অগ্রগতি রাখা হয়েছে।"))
      .setPositiveButton("OK",null).show();
    }
    boolean newer=ftag!=null&&compareVersion(ftag,Store.APP_VERSION)>0;
    String dismissed=Store.prefs(this).getString("dismissedUpdate","");
    if(newer&&fapk!=null&&(manual||!ftag.equals(dismissed))){
     new AlertDialog.Builder(this).setTitle(t("Update available","আপডেট আছে"))
      .setMessage(t("Elite Book "+ftag+" is available. You are on v"+Store.APP_VERSION+".",
                    "Elite Book "+ftag+" এসেছে। আপনি v"+Store.APP_VERSION+"-এ আছেন।"))
      .setPositiveButton(t("Update","আপডেট"),(d,w)->downloadUpdate(fapk,ftag))
      .setNegativeButton(t("Later","পরে"),(d,w)->Store.prefs(this).edit().putString("dismissedUpdate",ftag).apply())
      .show();
    }else if(manual&&!cu){
     String msg;
     if(ce!=null||re!=null)msg=t("Could not check online ("+(ce!=null?ce:re)+"). Your saved book list (catalog v"+Store.currentCatalogVersion(this)+") still works offline. Try again in a minute.",
                                  "অনলাইনে দেখা যায়নি ("+(ce!=null?ce:re)+")। সংরক্ষিত তালিকা (ক্যাটালগ v"+Store.currentCatalogVersion(this)+") অফলাইনে চলবে। এক মিনিট পর আবার চেষ্টা করুন।");
     else msg=t("You are up to date.\n\nElite Book v"+Store.APP_VERSION+" • "+Store.catalogCount(this)+" books • catalog v"+Store.currentCatalogVersion(this),
                "সব আপডেট আছে।\n\nElite Book v"+Store.APP_VERSION+" • "+Store.catalogCount(this)+"টি বই • ক্যাটালগ v"+Store.currentCatalogVersion(this));
     new AlertDialog.Builder(this).setTitle(t("Check for updates","আপডেট দেখুন"))
      .setMessage(msg).setPositiveButton("OK",null).show();
    }
   });
  });
 }
 void downloadUpdate(String apkUrl,String tag){
  LinearLayout box=col();box.setPadding(dp(20),dp(12),dp(20),dp(6));
  TextView label=tv(t("Downloading Elite Book "+tag+"…","Elite Book "+tag+" ডাউনলোড হচ্ছে…"),15,INK,false);
  ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
  bar.setMax(100);box.addView(label);add(box,bar,-1,-2,0,14,0,8);
  AlertDialog dlg=new AlertDialog.Builder(this).setTitle(t("Downloading update","আপডেট ডাউনলোড হচ্ছে"))
   .setView(box).setCancelable(false).create();
  dlg.show();
  pool.submit(()->{
   try{
    File dir=new File(getCacheDir(),"update");dir.mkdirs();
    File part=new File(dir,"EliteBook-update.apk.part");
    File dest=new File(dir,"EliteBook-update.apk");
    HttpURLConnection con=(HttpURLConnection)new URL(apkUrl).openConnection();
    con.setConnectTimeout(20000);con.setReadTimeout(60000);
    con.setRequestProperty("User-Agent","EliteBook/"+Store.APP_VERSION);
    int code=con.getResponseCode();
    if(code!=200)throw new IOException("HTTP "+code);
    long total=con.getContentLengthLong(),done=0;
    InputStream in=con.getInputStream();FileOutputStream out=new FileOutputStream(part);
    byte[] buf=new byte[32768];int n;long lastUi=0;
    while((n=in.read(buf))!=-1){
     out.write(buf,0,n);done+=n;
     if(System.currentTimeMillis()-lastUi>300){lastUi=System.currentTimeMillis();
      final long fd=done;runOnUiThread(()->{
       int pct=total>0?(int)(fd*100/total):0;bar.setProgress(pct);
       label.setText(t("Downloading Elite Book "+tag+"… ","Elite Book "+tag+" ডাউনলোড হচ্ছে… ")+pct+"% • "+mb(fd));});}
    }
    out.close();in.close();con.disconnect();
    if(part.length()<50000)throw new IOException("file too small");
    FileInputStream f=new FileInputStream(part);byte[] h=new byte[2];f.read(h);f.close();
    if(!(h[0]=='P'&&h[1]=='K'))throw new IOException("not an APK");
    java.util.zip.ZipFile z=new java.util.zip.ZipFile(part);z.close();
    if(dest.exists())dest.delete();
    if(!part.renameTo(dest))throw new IOException("save failed");
    runOnUiThread(()->{dlg.dismiss();promptInstall(dest,tag);});
   }catch(Exception e){
    runOnUiThread(()->{dlg.dismiss();
     new AlertDialog.Builder(this).setTitle(t("Update download failed","আপডেট ডাউনলোড হয়নি"))
      .setMessage(t("Check internet and try Check for updates again.","ইন্টারনেট দেখে আবার আপডেট দেখুন চাপুন।"))
      .setPositiveButton("OK",null).show();});
   }
  });
 }
 void promptInstall(File apk,String tag){
  new AlertDialog.Builder(this).setTitle(t("Ready to install","ইনস্টল করতে তৈরি"))
   .setMessage(t("Elite Book "+tag+" downloaded. Install now? Downloads and progress are kept.",
                 "Elite Book "+tag+" ডাউনলোড হয়েছে। এখন ইনস্টল করবেন? ডাউনলোড ও অগ্রগতি থাকবে।"))
   .setPositiveButton(t("Install","ইনস্টল"),(d,w)->installApk(apk))
   .setNegativeButton(t("Later","পরে"),null).show();
 }
 void installApk(File apk){
  if(Build.VERSION.SDK_INT>=26&&!getPackageManager().canRequestPackageInstalls()){
   Toast.makeText(this,t("Allow Elite Book to install updates, then tap Install again.",
                         "Elite Book-কে আপডেট ইনস্টলের অনুমতি দিন, তারপর আবার ইনস্টল চাপুন।"),Toast.LENGTH_LONG).show();
   try{startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
     Uri.parse("package:"+getPackageName())));}catch(Exception e){}
   return;
  }
  Intent i=new Intent(Intent.ACTION_VIEW);
  i.setDataAndType(Uri.parse("content://com.elitebook.reader.share/"+apk.getName()),
    "application/vnd.android.package-archive");
  i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_ACTIVITY_NEW_TASK);
  try{startActivity(i);}catch(Exception e){
   Toast.makeText(this,t("Installer could not open.","ইনস্টলার খোলা যায়নি।"),Toast.LENGTH_LONG).show();}
 }
 void menuRow(String icon,String label,View.OnClickListener click){
  LinearLayout r=row();r.setBackground(round(0xFFFFFFFF,16));r.setPadding(dp(14),dp(14),dp(14),dp(14));
  add(r,new OutlineIcon(this,icon,BLUE),dp(24),dp(24),0,0,12,0);
  TextView lab=tv(label,15,INK,false);lab.setSingleLine(true);
  lab.setEllipsize(android.text.TextUtils.TruncateAt.END);
  r.addView(lab,new LinearLayout.LayoutParams(0,-2,1));
  r.addView(tv("›",20,MUT,true));
  r.setOnClickListener(click);add(content,r,-1,-2,0,0,0,10);
 }
}
