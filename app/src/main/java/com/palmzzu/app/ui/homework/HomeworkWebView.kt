package com.palmzzu.app.ui.homework

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.util.Base64
import android.util.Log
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.palmzzu.app.AppGraph
import com.palmzzu.app.core.net.HttpClients
import com.palmzzu.app.domain.homework.FileChooserRequest
import com.palmzzu.app.domain.homework.HomeworkPlatform
import com.palmzzu.app.domain.homework.HomeworkTarget
import com.palmzzu.app.domain.homework.HomeworkTargets
import com.palmzzu.app.domain.homework.QrCandidate
import com.palmzzu.app.domain.homework.WebLinkPolicy
import com.palmzzu.app.domain.homework.WebLinkTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import kotlin.coroutines.resume

private const val TAG = "HomeworkWeb"

/** 雨课堂默认页最多尝试跳几次（登录浮层会让第一次跳转停在原地）。 */

/**
 * 雨课堂「首页」：登录浮层就挂在这几个地址上，只有从这里才值得往课程页跳。
 *
 * 注意 `/web` 会被 SPA 重定向到移动版 `/m/v2`（真机实测），
 * 只认 `/web` 的话自动跳转永远不触发。
 */
/** 占位课程名不能用来在列表里找课 */
private fun String.isGenericName(): Boolean =
    isBlank() || this in setOf("雨课堂课程", "学习通作业", "作业列表", "作业", "默认作业页")

private fun isYuketangHome(url: String?): Boolean {
    val host = runCatching { Uri.parse(url.orEmpty()).host }.getOrNull() ?: return false
    if (!WebLinkPolicy.isYuketangHost(host)) return false
    val path = runCatching { Uri.parse(url).path }.getOrNull().orEmpty().trimEnd('/')
    return path.isEmpty() || path in YUKETANG_HOME_PATHS
}

private val YUKETANG_HOME_PATHS = setOf("/web", "/m/v2", "/v2/web")

/**
 * 学习通登录页的脚本健康检查。
 *
 * 这三个函数是页面内联 onclick 直接调用的全局函数（`toRegister()`、`otherLogin(2)`、
 * `loginByPhoneAndPwd()`）。它们由 `passport2-static.chaoxing.com` 的 login.js 提供，
 * 那个域一旦被网络拦掉，按钮就只剩 CSS 的按压反馈 —— 实测真机就是这样。
 * 查不到时明确告诉用户，而不是让人反复点。
 */
/**
 * 从页面里读课程名（「当前课程」灰字、默认作业页的默认名都要用）。
 *
 * 学习通的作业页标题是「作业列表」，课程名只在侧边栏/面包屑里；
 * 雨课堂的标题是班级全名。这里按"最像课程名"的顺序取，取不到返回空串。
 */
/**
 * 记住"用户点的是哪门课"。
 *
 * 雨课堂的课程页只显示班级名（2026秋-金融学…），课程名（线性代数B）只出现在
 * 列表卡片上；点卡片时把它记进 window.__pzCourse，下一页就能读到。
 * 学习通的课程卡片同理，作为课程名的第一来源。
 */
internal const val JS_TRACK_COURSE_CLICK =
    "(function(){try{" +
        "if(window.__pzHook)return 'ok';window.__pzHook=true;" +
        "document.addEventListener('click',function(e){" +
        "try{var n=e.target;" +
        "for(var i=0;i<8&&n;i++,n=n.parentElement){" +
        "var txt=(n.innerText||'');var lines=txt.split('\\n');" +
        // 卡片是多行（课程名 / 教师 / 学期），取第一行当课程名；
        // 只取"点中的那点文字"会抓到教师名，跳转就点到别处去了
        "if(lines.length>=2){var first=lines[0].trim();" +
        "if(first.length>=2&&first.length<=24){window.__pzCourse=first;return;}}" +
        "}}catch(_){}} ,true);return 'ok';" +
        "}catch(e){return '';}})()"

/** 读取上面记下的课程名；没记到返回空串 */
internal const val JS_READ_COURSE_CLICK =
    "(function(){try{return (window.__pzCourse||'').toString();}catch(e){return '';}})()"

/**
 * 在课程列表里点开指定课程（雨课堂专用）。
 *
 * 它是单页应用：进了课程页地址仍然是 `/m/v2`，所以"存 URL 再跳"对它无效，
 * 唯一稳的做法是回到列表、按课程名点开那张卡。
 */
internal fun jsOpenCourse(name: String): String {
    val escaped = name.replace("\\", "\\\\").replace("'", "\\'")
    return "(function(){try{var want='$escaped';" +
        "var els=document.querySelectorAll('div,span,h1,h2,h3');" +
        "for(var i=0;i<els.length;i++){var t=(els[i].innerText||'').trim();" +
        "if(t===want){els[i].click();return 'ok';}}return 'miss';}catch(e){return 'err';}})()"
}

internal const val JS_COURSE_NAME =
    "(function(){try{" +
        "function t(e){return (e&&e.innerText?e.innerText:'').trim().replace(/\\s+/g,' ');}" +
        "var sels=['.courseName','#courseName','.course-name','.course_title','.courseTitle'," +
        "'.left .name','.nav .name','.breadcrumb a','.crumbs a','h1'];var out=[];" +
        "for(var i=0;i<sels.length;i++){var e=document.querySelector(sels[i]);" +
        "var v=t(e);if(v&&v.length<=30)out.push(v);}" +
        "out.push(document.title||'');return out.join('|');" +
        "}catch(e){return '';}})()"

internal const val JS_LOGIN_HEALTH =
    "(function(){try{" +
        "if(!document.querySelector('#phone')&&!document.querySelector('.lg-container'))return 'skip';" +
        "var fns=(typeof loginByPhoneAndPwd==='function'&&typeof toRegister==='function'" +
        "&&typeof otherLogin==='function');" +
        "if(!fns)return 'missing';" +
        // 函数在、但 jQuery 没了：实测小米 15 上是 jquery.min.js 解析到一半报
        // "Unexpected end of input"，随后 $ 未定义，所有 onclick 一执行就抛错。
        "return (typeof jQuery!=='undefined')?'ok':'nojq';" +
        "}catch(e){return 'missing';}})()"


/**
 * 登录页现场诊断：只打日志，不改页面。
 *
 * 目的是区分三种「点了没反应」：
 *  1. 页面脚本没加载（关键函数是 undefined）→ `*Type=undefined`；
 *  2. 脚本在，但 `javascript:` 链接的 onclick 没被编译 → `firstLinkOnclick=undefined`；
 *  3. 两者都正常，但手指的触摸没有变成 click → 用户点过之后日志里**没有** `DIAG click`。
 *
 * 不在页面里自动点击：那会真的把用户带到注册页。改为挂一个捕获阶段的监听，
 * 用户自己点的时候把 target 打出来。
 */
internal const val JS_DIAGNOSE =
    "(function(){try{var out=[];" +
        "out.push('jq='+(typeof window.jQuery));" +
        "out.push('toRegister='+(typeof window.toRegister));" +
        "out.push('otherLogin='+(typeof window.otherLogin));" +
        "out.push('loginByPhoneAndPwd='+(typeof window.loginByPhoneAndPwd));" +
        "out.push('hasAgreePolicy='+(typeof window.hasAgreePolicy));" +
        "var as=document.querySelectorAll('a[href]'),jsN=0,first=null;" +
        "for(var i=0;i<as.length;i++){var a=as[i];var h=(a.getAttribute('href')||'').toLowerCase();" +
        "if(h.indexOf('javascript:')!==0)continue;jsN++;if(!first)first=a;}" +
        "out.push('jsLinks='+jsN);" +
        "if(first)out.push('firstLinkOnclick='+(typeof first.onclick)+' text='+(first.textContent||'').trim().slice(0,8));" +
        "out.push('scale='+(window.visualViewport?window.visualViewport.scale:1));" +
        "out.push('vw='+window.innerWidth+' docW='+document.documentElement.scrollWidth);" +
        "console.log('DIAG '+out.join(' | '));" +
        "window.__palmClicks=0;" +
        "document.addEventListener('click',function(e){window.__palmClicks++;" +
        "if(window.__palmClicks>12)return;var t=e.target||{};" +
        "console.log('DIAG click '+(t.tagName||'?')+' cls='+(t.className||'')+' txt='+((t.textContent||'').trim().slice(0,10)));},true);" +
        "document.addEventListener('touchstart',function(e){if(window.__palmTouches===undefined)window.__palmTouches=0;" +
        "window.__palmTouches++;if(window.__palmTouches>6)return;var t=e.target||{};" +
        "console.log('DIAG touch n='+e.touches.length+' '+(t.tagName||'?')+' txt='+((t.textContent||'').trim().slice(0,10)));},true);" +
        "}catch(e){console.log('DIAG fatal '+e);}})()"


/**
 * 修掉 `<a href="javaScript:void(0)" onclick="...">` 在新内核上的「点了没反应」。
 *
 * 学习通三个入口都是这个写法：onclick 里 `location.href = url` 启动跳转，
 * 紧接着 href 的 `javascript:void(0)` 也发起一次导航，把前一次覆盖掉。
 * 桌面内核与旧版 WebView 上顺序恰好没事，小米 15 的 Android 17 内核上就表现为：
 * click 事件正常、onclick 正常执行、页面纹丝不动。
 *
 * 只对「href 是 javascript: 且本身带 onclick」的链接 preventDefault，
 * 不影响 onclick 的执行，也不碰真正的脚本链接。
 */
internal const val JS_FIX_JS_HREF =
    "(function(){try{" +
        "if(window.__palmJsHrefFix)return 'done';window.__palmJsHrefFix=1;" +
        "document.addEventListener('click',function(e){" +
        "var n=e.target,a=null;" +
        "while(n&&n!==document){if(n.tagName==='A'){a=n;break;}n=n.parentNode;}" +
        "if(!a)return;" +
        "var h=(a.getAttribute('href')||'').toLowerCase();" +
        "if(h.indexOf('javascript:')!==0)return;" +
        "if(!(a.getAttribute('onclick')||'').length)return;" +
        "e.preventDefault();" +
        "console.log('DIAG jsHrefPrevented '+(a.textContent||'').trim().slice(0,10));" +
        "},true);" +
        "console.log('DIAG jsHrefFix installed');" +
        "}catch(err){console.log('DIAG jsHrefFix fail '+err);}})()"


/**
 * 登录方式收敛：两个平台都只留手机号（账号）登录。
 *
 * - 学习通：默认就是手机号 + 密码，把底部「其他登录方式」（微信/QQ）藏掉；
 * - 长江雨课堂：默认是微信扫码，点它自己的「账号登录」切换按钮切过去，
 *   并把「微信快捷登录 / 扫码登录」那一排藏掉。
 *
 * 不改页面逻辑，只做「点它自己的切换按钮 + 隐藏多余入口」，页面更新时失效也只是回到原样。
 */
internal const val JS_PHONE_LOGIN_ONLY =
    "(function(){try{" +
        "var host=location.hostname.toLowerCase();" +
        "if(/(^|[.])chaoxing[.](com|cn)$/.test(host)){" +
        "var other=document.querySelector('.otherLogin');if(other)other.style.display='none';}" +
        "if(!/(^|[.])yuketang[.]cn$/.test(host))return 'skip';" +
        "function hideQr(){" +
        "var qr=document.querySelectorAll('.tip_wechat,.qr-switch-row');" +
        "for(var i=0;i<qr.length;i++)qr[i].style.display='none';}" +
        // 账号表单在二维码模式下也存在于 DOM 里（display:none），
        // 所以必须看它有没有实际尺寸，不能只看元素在不在。
        "function accountVisible(){" +
        "var pw=document.querySelectorAll('input[type=password]');" +
        "for(var i=0;i<pw.length;i++){" +
        "var r=pw[i].getBoundingClientRect();" +
        "if(r.width>10&&r.height>10)return true;}" +
        "return false;}" +
        // 有些实现认 mousedown/mouseup 而不是 click，整套派发一遍最稳。
        "function tap(el){" +
        "['mouseover','mousedown','mouseup','click'].forEach(function(t){" +
        "try{el.dispatchEvent(new MouseEvent(t,{bubbles:true,cancelable:true,view:window}));}catch(e){}});}" +
        // 这是二态切换，点第二次会切回二维码，所以最多两次。
        "var tries=0,waits=0;" +
        "function step(){" +
        "var box=document.querySelector('.mabox');" +
        "if(!box){if(waits++<12)setTimeout(step,500);return;}" +
        "if(accountVisible()){hideQr();" +
        // 连「切回扫码登录」的按钮一起藏掉：需求是只留手机号登录，留着入口只会点回去。
        "var sw=box.querySelectorAll('.changeImg,.way-tips');" +
        "for(var j=0;j<sw.length;j++)sw[j].style.display='none';" +
        "console.log('DIAG accountReady');return;}" +
        "if(tries>=2){console.log('DIAG accountFailed');return;}" +
        "tries++;" +
        "var target=box.querySelector('.changeImg')||box.querySelector('.way-tips')||box;" +
        "tap(target);" +
        "console.log('DIAG accountTap n='+tries);" +
        "setTimeout(step,1600);" +
        "}" +
        "setTimeout(step,600);" +
        "}catch(e){console.log('DIAG loginOnly fail '+e);}})()"


/**
 * 量页面实际需要的宽度，用于给雨课堂这种「移动 viewport + PC 版式」的页面算缩放比。
 * 它的 body 是 overflow:hidden，scrollWidth 永远等于视口宽，只有卡片右边界是真的。
 */
internal const val JS_PAGE_WIDTH =
    "(function(){try{var d=document.documentElement;" +
        "var w=Math.max(d?d.scrollWidth:0,document.body?document.body.scrollWidth:0);" +
        "var card=document.querySelector('.login-box')||document.querySelector('.wrapper-inner');" +
        "var right=card?Math.round(card.getBoundingClientRect().right):0;" +
        "return window.innerWidth+'|'+(w||0)+'|'+right;}catch(e){return '0|0|0';}})()"

/** 收集页面所有图片，交给 QrPicker 挑二维码。 */
internal const val JS_COLLECT_IMAGES =
    "(function(){var out=[];var imgs=document.images||[];" +
        "for(var i=0;i<imgs.length;i++){var img=imgs[i];var src=img.currentSrc||img.src||'';if(!src)continue;" +
        "var r=img.getBoundingClientRect();" +
        "out.push({src:src,w:Math.round(r.width||img.naturalWidth||0),h:Math.round(r.height||img.naturalHeight||0)," +
        "hint:((img.alt||'')+' '+(img.className||'')+' '+(img.id||''))});}" +
        "return JSON.stringify(out);})()"

/**
 * 找当前屏幕内“第一道完整可见的选择题”题块，返回 `l,t,r,b,vw,vh`（CSS px）。
 *
 * 学习通电脑版作业页一屏可能排好几道题，整屏截图交给模型会答错题；
 * 这里只挑包含 A–D 选项、完整落在**可视视口**（兼容缩放/滚动的 visualViewport）里的题块；
 * 优先使用题目语义明确的容器，避开把整张卷子/答题卡当一题；支持同源 iframe。
 * 找不到（跨域 iframe/答案卡/改版）返回空串，由框选层使用默认选区让用户自己框。
 */
internal const val JS_FIND_VISIBLE_CHOICE_QUESTION = """(function(){try{
var vv=window.visualViewport;
var vw=(vv&&vv.width)||window.innerWidth||document.documentElement.clientWidth||0;
var vh=(vv&&vv.height)||window.innerHeight||document.documentElement.clientHeight||0;
var ox=(vv&&vv.offsetLeft)||0;
var oy=(vv&&vv.offsetTop)||0;
if(vw<=0||vh<=0)return '';
var strong=['.TiMu','.questionLi','.question-item','.single-question','[data-questionid]'];
var weak=['[class*="TiMu"]','[class*="timu"]','[class*="question-item"]','[class*="single-question"]','[class*="question"]'];
function collect(selList,out){
  function walk(doc,baseX,baseY,depth){
    if(!doc||depth>2)return;
    for(var s=0;s<selList.length;s++){
      var list;
      try{list=doc.querySelectorAll(selList[s]);}catch(e){continue;}
      for(var i=0;i<list.length&&out.length<160;i++){
        var el=list[i];
        if(!el||!el.getBoundingClientRect)continue;
        var r=el.getBoundingClientRect();
        out.push({el:el,left:r.left+baseX,top:r.top+baseY,right:r.right+baseX,bottom:r.bottom+baseY});
      }
    }
    var frames;
    try{frames=doc.querySelectorAll('iframe');}catch(e){return;}
    for(var f=0;f<frames.length&&depth<2;f++){
      try{
        var frame=frames[f];
        var fdoc=frame.contentDocument;
        if(!fdoc)continue;
        var fr=frame.getBoundingClientRect();
        walk(fdoc,baseX+fr.left+(frame.clientLeft||0),baseY+fr.top+(frame.clientTop||0),depth+1);
      }catch(e){}
    }
  }
  walk(document,0,0,0);
}
function pick(items){
  var valid=[];
  for(var i=0;i<items.length;i++){
    var it=items[i];
    var left=it.left-ox,top=it.top-oy,right=it.right-ox,bottom=it.bottom-oy;
    var w=right-left,h=bottom-top;
    if(w<vw*0.35||h<40||h>vh*0.92)continue;
    if(left<-4||top<-4||right>vw+4||bottom>vh+4)continue;
    var text=(it.el.innerText||it.el.textContent||'').replace(/\s+/g,' ');
    if(text.length<12)continue;
    var typeHits=text.match(/单选题|多选题|单项选择题|多项选择题/g);
    if(typeHits&&typeHits.length>1)continue;
    var optionHits=(text.match(/(?:^|\s)[A-D][.．、:：]/g)||[]).length;
    if(optionHits<2)continue;
    valid.push({left:left,top:top,right:right,bottom:bottom,area:w*h});
  }
  if(!valid.length)return null;
  // 取屏幕最上方那道题；同一题经常同时命中外层题卡和内层题块（外层只多几像素 padding，
  // 还可能带答案区），所以在顶部近似对齐的候选里选面积最小的内层节点。
  var minTop=valid[0].top;
  for(var i=1;i<valid.length;i++){if(valid[i].top<minTop)minTop=valid[i].top;}
  var best=null;
  for(var i=0;i<valid.length;i++){
    var c=valid[i];
    if(c.top>minTop+48)continue;
    if(!best||c.area<best.area||(c.area===best.area&&c.left<best.left)){best=c;}
  }
  return best;
}
var raw=[];
collect(strong,raw);
var best=pick(raw);
if(!best){raw=[];collect(weak,raw);best=pick(raw);}
if(!best)return '';
var l=Math.max(0,Math.min(vw,best.left));
var t=Math.max(0,Math.min(vh,best.top));
var rr=Math.max(0,Math.min(vw,best.right));
var bb=Math.max(0,Math.min(vh,best.bottom));
if(rr-l<vw*0.25||bb-t<32)return '';
return l+','+t+','+rr+','+bb+','+vw+','+vh;
}catch(e){return '';}})()"""

/**
 * 作业页的 WebView 装配。
 *
 * 这里解决的每一个「点了没反应」都是实测出来的，不是猜的：
 *  1. 学习通协议弹窗是 `position:fixed` + 全屏 `.mask`，遮住整页 —— 弹窗外的一切都点不到；
 *  2. 《隐私政策》《客服》是 `target="_blank"`，WebView 不开多窗口时点击静默失败；
 *  3. 第三方登录会落到 `weixin://`，原先只放行 http(s)，于是整个点击被吞掉；
 *  4. 登录成功跳 `http://i.mooc.chaoxing.com`（明文），被 Android 明文策略拦下；
 *  5. 页面若用 `confirm()` 确认协议，默认 WebChromeClient 直接返回 false，脚本卡死。
 *
 * 另外给「扫码登录」补了一条出口：长按/按钮把二维码原图存进相册，
 * 微信「扫一扫 → 相册」一次识别，不必再截图。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun rememberHomeworkWebView(
    onProgress: (Int) -> Unit,
    onPageError: (String?) -> Unit,
    onFileChooser: (FileChooserRequest, ValueCallback<Array<Uri>>) -> Unit,
    onMessage: (String) -> Unit,
    /** 页面地址变化（供「当前课程」灰字判断与考试页判定），主框架跳转或 SPA 路由切换时回调。 */
    onPageUrl: (String?) -> Unit = {},
    /** 页面标题变化：设定默认作业页时用它做默认课程名；考试页判定也依赖它（含 SPA 标题更新）。 */
    onPageTitle: (String?) -> Unit = {},
    /** 用户在列表里点过的那门课的名字（雨课堂的课程页本身只有班级名）。 */
    onCourseHint: (String?) -> Unit = {},
    /** 两个平台的默认落点；对应平台为空表示不跳转。 */
    defaultTargets: HomeworkTargets = HomeworkTargets(),
): WebView {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val progressState = rememberUpdatedState(onProgress)
    val errorState = rememberUpdatedState(onPageError)
    val chooserState = rememberUpdatedState(onFileChooser)
    val messageState = rememberUpdatedState(onMessage)

    // window.open 出来的临时 WebView 必须留引用，否则会被 GC 掉、新窗口白开。
    val windowPool = remember { mutableListOf<WebView>() }
    // 页面脚本的真实报错：健康检查失败时用它区分「网络没拿到脚本」和「内核太旧语法报错」。
    val jsErrors = remember { mutableListOf<String>() }
    // 「jQuery 没下完整」只自动重载一次，避免网络真断时无限刷新。
    val scriptRetried = remember { mutableStateOf(false) }
    val targetsState = rememberUpdatedState(defaultTargets)
    val pageUrlState = rememberUpdatedState(onPageUrl)
    val pageTitleState = rememberUpdatedState(onPageTitle)
    val courseHintState = rememberUpdatedState(onCourseHint)
    // 雨课堂：量一次页面宽度 → setInitialScale → 重新加载，只做一次。
    val fitScale = remember { mutableStateOf(0) }
    val lastHost = remember { mutableStateOf<String?>(null) }

    val lastHintAt = remember { mutableMapOf<String, Long>() }

    fun hint(text: String) {
        messageState.value(text)
    }

    /** 同一个协议只提示一次，避免页面反复请求外跳时刷屏。 */
    fun hintOnce(key: String, text: String) {
        val now = System.currentTimeMillis()
        val last = lastHintAt[key] ?: 0L
        if (now - last < 4000L) return
        lastHintAt[key] = now
        hint(text)
    }

    fun openExternal(uri: Uri): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun handleUri(uri: Uri): Boolean = when (WebLinkPolicy.classify(uri.toString())) {
        WebLinkTarget.IN_PAGE -> false
        WebLinkTarget.EXTERNAL_APP -> {
            if (!openExternal(uri)) {
                hintOnce("ext:${uri.scheme}", "没有能打开 ${uri.scheme}:// 的应用，先装微信再试")
            }
            true
        }
        WebLinkTarget.BLOCKED -> {
            val scheme = uri.scheme?.lowercase()
            if (WebLinkPolicy.isPageScriptScheme(scheme)) {
                // javascript:/about:/data: 是页面自己的事，交回 WebView。
                // 这里返回 true 会让学习通的 onclick 在某些内核上失效（实测表现：按钮有按压感但没反应）。
                false
            } else {
                hintOnce("blocked:$scheme", "这个链接需要外部应用打开，已拦住：$scheme://")
                true
            }
        }
    }

    fun showJsDialog(
        owner: Context?,
        message: String?,
        result: JsResult?,
        kind: Kind,
        defaultValue: String? = null,
    ): Boolean {
        val activity = owner?.findActivity()
        if (activity == null || result == null) {
            result?.cancel()
            return true
        }
        val builder = AlertDialog.Builder(activity)
            .setCancelable(false)
            .setTitle(
                when (kind) {
                    Kind.ALERT -> "页面提示"
                    Kind.CONFIRM -> "页面请求确认"
                    Kind.PROMPT -> "页面需要输入"
                },
            )
        if (kind == Kind.PROMPT) {
            val input = EditText(activity).apply {
                setText(defaultValue.orEmpty())
                setSingleLine()
            }
            builder.setView(input)
            builder.setPositiveButton("确定") { _, _ ->
                (result as? JsPromptResult)?.confirm(input.text.toString())
            }
        } else {
            builder.setMessage(message.orEmpty())
            builder.setPositiveButton(if (kind == Kind.CONFIRM) "确定" else "好") { _, _ ->
                result.confirm()
            }
        }
        builder.setNegativeButton("取消") { _, _ -> result.cancel() }
        runCatching { builder.show() }.onFailure { result.cancel() }
        return true
    }

    val webView = remember {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                // 关键：不开多窗口，target="_blank" 的隐私政策/客服链接点了会静默失败。
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                // 作业页面是浅色 H5；让系统别套强制深色，否则题干会变灰底黑字。
                @Suppress("DEPRECATION")
                runCatching { forceDark = WebSettings.FORCE_DARK_OFF }
            }
            setBackgroundColor(android.graphics.Color.WHITE)
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    errorState.value(null)
                    progressState.value(5)
                    // 主框架开始跳转就更新地址并清空旧标题：考试页判定要尽早生效，
                    // 避免短暂沿用上一个作业页的标题放行「检查一下」。
                    if (!url.isNullOrBlank()) pageUrlState.value(url)
                    pageTitleState.value(null)
                    // 换站点（学习通 ↔ 雨课堂）时缩放要重算。
                    val host = runCatching { Uri.parse(url).host }.getOrNull()
                    if (host != null && host != lastHost.value) {
                        lastHost.value = host
                        fitScale.value = 0
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    // 退出页面时 cookie 要落盘，否则进程被杀后登录态丢失。
                    CookieManager.getInstance().flush()

                    // 学习通通知同步：会话只从现有作业 WebView 捕获（不另做登录、不存密码）。
                    // 对学习通域名页面，把各学习通域名的 Cookie 合并交给会话存储；不阻塞、不抛异常。
                    runCatching {
                        val pageHost = runCatching { Uri.parse(url).host }.getOrNull()
                        if (WebLinkPolicy.isChaoxingHost(pageHost)) {
                            val cm = CookieManager.getInstance()
                            val cookies = LinkedHashMap<String, String>()
                            // 通用域名在前、更具体的域名在后：合并时后者覆盖同名 key
                            listOf(
                                "https://i.chaoxing.com/",
                                "https://mooc1-api.chaoxing.com/",
                                "https://notice.chaoxing.com/",
                                // 定位签到接口在 mobilelearn.chaoxing.com（P0-1：采集域名补齐）
                                "https://mobilelearn.chaoxing.com/",
                            ).forEach { domain ->
                                val header = cm.getCookie(domain)
                                if (!header.isNullOrBlank()) cookies[domain] = header
                            }
                            if (!url.isNullOrBlank()) {
                                val header = cm.getCookie(url)
                                if (!header.isNullOrBlank()) cookies[url] = header
                            }
                            if (cookies.isNotEmpty()) AppGraph.xuexitongSession.onWebViewCookies(cookies)
                        }
                    }

                    val target = view ?: return
                    pageUrlState.value(url)
                    pageTitleState.value(target.title)
                    // 钩住"点卡片"这件事：课程名在列表卡片上，点进课程页后就没了
                    runCatching { target.evaluateJavascript(JS_TRACK_COURSE_CLICK) { } }
                    runCatching {
                        target.evaluateJavascript(JS_READ_COURSE_CLICK) { raw ->
                            val hint = raw?.trim('"')?.trim().orEmpty()
                            if (hint.isNotEmpty()) courseHintState.value(hint)
                        }
                    }

                    // 这两段对所有页面无条件注入，脚本内部按域名自己判断：
                    //  - javascript: 占位链接的导航修复；
                    //  - 登录方式只留手机号（学习通藏掉「其他登录方式」，雨课堂切到账号登录）。
                    // 曾经把它们写在下面对「超星域名」的判断之后，结果雨课堂整段被跳过。
                    runCatching { target.evaluateJavascript(JS_FIX_JS_HREF) { } }
                    target.postDelayed(
                        { runCatching { target.evaluateJavascript(JS_PHONE_LOGIN_ONLY) { } } },
                        1_500L,
                    )

                    val host = runCatching { Uri.parse(url).host }.getOrNull()

                    // 雨课堂：页面声明 width=device-width 却按 683px 的 PC 版式排版，
                    // 右侧登录卡片被裁且滚不过去。useWideViewPort=false 让它的 viewport 失效，
                    // 再用 setInitialScale 按比例缩到整页可见 —— 两者必须一起用，
                    // 而且改完设置要重新 loadUrl 才生效（reload() 不应用 initialScale）。
                    if (WebLinkPolicy.isYuketangHost(host) && fitScale.value == 0) {
                        target.postDelayed(
                            {
                                runCatching {
                                    target.evaluateJavascript(JS_PAGE_WIDTH) { raw ->
                                        val parts = raw?.trim('"').orEmpty().split('|')
                                        val scroll = parts.getOrNull(1)?.toFloatOrNull() ?: 0f
                                        val cardRight = parts.getOrNull(2)?.toFloatOrNull() ?: 0f
                                        val pageWidth = maxOf(scroll, cardRight)
                                        val density = target.resources.displayMetrics.density
                                        val screenDp = if (density > 0f) target.width / density else 0f
                                        Log.i(TAG, "fit measure pageW=$pageWidth screenDp=$screenDp")
                                        if (pageWidth > screenDp + 4f && screenDp > 0f) {
                                            // 下限 50%：测得偏大时（页面还没稳定）会算出 30% 那种
                                            // "整页缩成一小块"的结果，宁可稍宽也不让人看不清。
                                            val percent =
                                                (screenDp * 100f / pageWidth).toInt().coerceIn(50, 100)
                                            fitScale.value = percent
                                            Log.i(TAG, "fit apply percent=$percent")
                                            target.setInitialScale(percent)
                                            val current = target.url
                                            if (current != null) target.loadUrl(current)
                                        } else {
                                            fitScale.value = 100
                                        }
                                    }
                                }
                            },
                            1_200L,
                        )
                    }

                    // 以下只针对学习通登录页：脚本健康检查 + 现场诊断。
                    if (!WebLinkPolicy.isChaoxingHost(host)) return

                    // 脚本是异步加载的，等 2 秒再判，避免把「还没到」误判成「加载失败」。
                    target.postDelayed(
                        {
                            runCatching {
                                target.evaluateJavascript(JS_LOGIN_HEALTH) { raw ->
                                    when {
                                        raw?.contains("nojq") == true -> {
                                            // jQuery 只下到一半：函数体在、$ 不在，整页交互全废。
                                            // 绝大多数是 WebView 缓存里存了残缺副本，清掉重下即可。
                                            if (!scriptRetried.value) {
                                                scriptRetried.value = true
                                                messageState.value("学习通的 jQuery 脚本没下完整，正在重新加载…")
                                                target.settings.cacheMode = WebSettings.LOAD_NO_CACHE
                                                target.clearCache(true)
                                                target.reload()
                                            } else {
                                                messageState.value(
                                                    "学习通的 jQuery 脚本一直下不完整（网络截断）。" +
                                                        "换成手机流量再试，或先连 WiFi 更新系统 WebView",
                                                )
                                            }
                                        }

                                        raw?.contains("missing") == true -> {
                                            val scriptError = jsErrors.firstOrNull()
                                            messageState.value(
                                                if (scriptError != null) {
                                                    "学习通页面脚本报错：${scriptError.take(70)}。" +
                                                        "多半是系统 WebView 版本过旧，先点刷新试试"
                                                } else {
                                                    "学习通页面脚本没加载成功（网络没拿到它的脚本）。" +
                                                        "先点右上角刷新；仍不行换成手机流量再试"
                                                },
                                            )
                                        }

                                        raw?.contains("ok") == true -> {
                                            // 自动重载成功后把缓存策略恢复，避免后续页面都绕过缓存。
                                            if (scriptRetried.value) {
                                                target.settings.cacheMode = WebSettings.LOAD_DEFAULT
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        2_000L,
                    )
                    // 健康检查之后再做一次现场诊断：日志里能看到关键函数类型、
                    // javascript: 链接的 onclick 是否被编译、以及模拟点击能否跳转。
                    target.postDelayed(
                        { runCatching { target.evaluateJavascript(JS_DIAGNOSE) { } } },
                        3_500L,
                    )
                }

                /**
                 * 单页应用（雨课堂）路由切换不会重新触发 onPageFinished，
                 * 地址变化靠这个回调同步，考试页判定与「当前课程」都吃它。
                 */
                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    if (!url.isNullOrBlank()) pageUrlState.value(url)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    if (request?.isForMainFrame == true) {
                        errorState.value("打不开这个页面：${error?.description ?: "网络错误"}")
                    }
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return false
                    return handleUri(uri)
                }
            }

            webChromeClient = object : WebChromeClient() {
                /**
                 * SPA 页面切换路由时 document.title 会变，但没有 onPageFinished；
                 * 这里同步标题，考试页判定（标题含「考试/试卷」等）才能跟上。
                 */
                override fun onReceivedTitle(view: WebView?, title: String?) {
                    pageTitleState.value(title?.takeIf { it.isNotBlank() })
                }

                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    progressState.value(newProgress)
                }

                override fun onConsoleMessage(message: ConsoleMessage?): Boolean {
                    // 页面自身的 JS 报错只有这里能看到；真机排障全靠它。
                    val text = message?.message().orEmpty()
                    Log.i(
                        TAG,
                        "console ${message?.messageLevel()} $text " +
                            "@${message?.sourceId()}:${message?.lineNumber()}",
                    )
                    val isError = message?.messageLevel() == ConsoleMessage.MessageLevel.ERROR ||
                        text.contains("Uncaught", ignoreCase = true)
                    if (isError && jsErrors.size < 5) jsErrors += text
                    return true
                }

                /** target=_blank / window.open：把新窗口的地址交给主 WebView 同页加载。 */
                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message?,
                ): Boolean {
                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                    val parent = view ?: return false
                    val child = WebView(parent.context).apply {
                        settings.javaScriptEnabled = true
                        webViewClient = object : WebViewClient() {
                            private var forwarded = false

                            private fun forward(target: String?) {
                                if (forwarded || target.isNullOrBlank()) return
                                forwarded = true
                                parent.post { parent.loadUrl(target) }
                            }

                            override fun shouldOverrideUrlLoading(
                                v: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                forward(request?.url?.toString())
                                return true
                            }

                            override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
                                forward(url)
                            }
                        }
                    }
                    transport.webView = child
                    resultMsg.sendToTarget()
                    windowPool += child
                    return true
                }

                /** 默认实现不弹框、直接返回 false —— 页面里的 confirm 会永远拿到「取消」。 */
                override fun onJsAlert(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: JsResult?,
                ): Boolean = showJsDialog(view?.context, message, result, Kind.ALERT)

                override fun onJsConfirm(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: JsResult?,
                ): Boolean = showJsDialog(view?.context, message, result, Kind.CONFIRM)

                override fun onJsPrompt(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    defaultValue: String?,
                    result: JsPromptResult?,
                ): Boolean = showJsDialog(view?.context, message, result, Kind.PROMPT, defaultValue)

                override fun onShowFileChooser(
                    view: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?,
                ): Boolean {
                    val callback = filePathCallback ?: return false
                    val params = fileChooserParams ?: return false
                    Log.i(
                        TAG,
                        "onShowFileChooser accept=${params.acceptTypes?.joinToString()} mode=${params.mode}",
                    )
                    chooserState.value(
                        FileChooserRequest(
                            acceptTypes = params.acceptTypes?.toList().orEmpty(),
                            multiple = params.mode == FileChooserParams.MODE_OPEN_MULTIPLE,
                        ),
                        callback,
                    )
                    return true
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    // 本应用没有声明 CAMERA/RECORD_AUDIO；网页里的「扫一扫」走不通，
                    // 但拍照上传已由应用内素材库接管，不在这里补摄像头权限。
                    request?.deny()
                    hint("页面想调用摄像头/麦克风，本应用未授权；拍照请用素材库的「拍照」按钮")
                }

                override fun onGeolocationPermissionsShowPrompt(
                    origin: String?,
                    callback: android.webkit.GeolocationPermissions.Callback?,
                ) {
                    callback?.invoke(origin, false, false)
                }
            }

            setDownloadListener { url, _, _, _, _ ->
                val uri = runCatching { Uri.parse(url) }.getOrNull()
                if (uri == null || !openExternal(uri)) hint("这个文件下载不了，可以先在浏览器里打开")
            }

            // 长按二维码直接存相册：微信「扫一扫 → 相册」一次识别。
            setOnLongClickListener {
                val hit = hitTestResult
                val extra = hit.extra
                val isImage = hit.type == WebView.HitTestResult.IMAGE_TYPE ||
                    hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                if (isImage && !extra.isNullOrBlank()) {
                    scope.launch {
                        saveImageToGallery(context, extra) { messageState.value(it) }
                    }
                    true
                } else {
                    false
                }
            }
        }
    }

    return webView
}

private enum class Kind { ALERT, CONFIRM, PROMPT }

/** Context 可能是 ContextWrapper，逐层找 Activity —— 原生对话框需要一个 Activity。 */
internal fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

/**
 * 把网页图片存进系统相册（不是应用私有目录）。
 *
 * 只有存进相册，微信「扫一扫 → 右上角相册」才选得到；存进私有目录等于没存。
 * minSdk 31，走 MediaStore 不需要任何存储权限。
 */
internal suspend fun saveImageToGallery(
    context: Context,
    source: String,
    onMessage: (String) -> Unit,
) {
    val bytes = withContext(Dispatchers.IO) {
        runCatching {
            when {
                source.startsWith("data:image") ->
                    Base64.decode(source.substringAfter(',', ""), Base64.DEFAULT)

                source.startsWith("http", ignoreCase = true) ->
                    HttpClients.asset.newCall(Request.Builder().url(source).build()).execute().use { response ->
                        if (!response.isSuccessful) error("图片下载失败（HTTP ${response.code}）")
                        response.body?.bytes() ?: error("图片内容为空")
                    }

                else -> error("长按的不是可保存的图片")
            }
        }
    }.getOrElse {
        onMessage(it.message ?: "保存失败，换一张图试试")
        return
    }

    if (!writeImageToGallery(context, bytes, "PalmZZU_qr")) {
        onMessage("保存到相册失败，检查系统存储空间")
        return
    }
    onMessage("二维码已存相册 → 微信「扫一扫」→ 右上角相册；扫不出说明这张不是登录码，等二维码显示完整再点一次")
}

/** 读取页面上的图片清单；evaluateJavascript 的结果是「JSON 字符串的 JSON 字面量」。 */
internal suspend fun WebView.collectQrCandidates(): List<QrCandidate> {
    val raw = suspendCancellableCoroutine<String?> { continuation ->
        evaluateJavascript(JS_COLLECT_IMAGES) { value -> continuation.resume(value) }
    } ?: return emptyList()

    val inner = runCatching { Json.decodeFromString<String>(raw) }.getOrNull() ?: return emptyList()
    val array = runCatching { Json.parseToJsonElement(inner) as? JsonArray }.getOrNull() ?: return emptyList()
    return array.mapNotNull { element ->
        val obj = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
        val src = runCatching { obj["src"]!!.jsonPrimitive.content }.getOrNull() ?: return@mapNotNull null
        QrCandidate(
            src = src,
            width = runCatching { obj["w"]!!.jsonPrimitive.content.toInt() }.getOrDefault(0),
            height = runCatching { obj["h"]!!.jsonPrimitive.content.toInt() }.getOrDefault(0),
            hint = runCatching { obj["hint"]!!.jsonPrimitive.content }.getOrDefault(""),
        )
    }
}

