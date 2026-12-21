(function () {
  'use strict';

  // 私有区占位符：先保护公式，再把正文按轻量 Markdown 建 DOM。
  // 所有模型文本一律走 textContent / createTextNode，绝不拼 innerHTML；
  // KaTeX 输出是唯一的例外，且固定 trust:false。
  var PH_INLINE = '\uE000';
  var PH_INLINE_END = '\uE001';
  var PH_DISPLAY = '\uE002';
  var PH_DISPLAY_END = '\uE003';
  var INLINE_RE = new RegExp(PH_INLINE + '(\\d+)' + PH_INLINE_END + '|' + PH_DISPLAY + '(\\d+)' + PH_DISPLAY_END, 'g');
  var DISPLAY_ONLY_RE = new RegExp('^\\s*' + PH_DISPLAY + '(\\d+)' + PH_DISPLAY_END + '\\s*$');
  var HEADING_RE = /^\s{0,3}#{1,6}\s+(.*)$/;
  var UL_RE = /^\s*[-*+]\s+(.*)$/;
  var OL_RE = /^\s*(\d+)[.)]\s+(.*)$/;

  var currentSeq = 0;
  var resizeObserver = null;
  var rafHandle = 0;
  var resizeRafHandle = 0;

  // 切成 [文本 | 行内公式 | 行间公式] 三类片段。
  // 支持 $...$ / $$...$$ / \(...\) / \[...\]，模型用哪种都能吃。
  function splitSegments(text) {
    var pattern = /\$\$([\s\S]+?)\$\$|\$([^$\n]+?)\$|\\\[([\s\S]+?)\\\]|\\\(([\s\S]+?)\\\)/g;
    var out = [];
    var last = 0;
    var m;
    while ((m = pattern.exec(text)) !== null) {
      if (m.index > last) out.push({ type: 'text', value: text.slice(last, m.index) });
      if (m[1] !== undefined) out.push({ type: 'display', value: m[1] });
      else if (m[2] !== undefined) out.push({ type: 'inline', value: m[2] });
      else if (m[3] !== undefined) out.push({ type: 'display', value: m[3] });
      else out.push({ type: 'inline', value: m[4] });
      last = pattern.lastIndex;
    }
    if (last < text.length) out.push({ type: 'text', value: text.slice(last) });
    return out;
  }

  // 把公式替换为占位符；行间公式两侧补空行，保证它成为独立块。
  function protect(text) {
    var segments = splitSegments(text || '');
    var formulas = [];
    var protectedText = '';
    for (var i = 0; i < segments.length; i++) {
      var seg = segments[i];
      if (seg.type === 'text') {
        protectedText += seg.value;
      } else {
        var index = formulas.length;
        formulas.push({ tex: seg.value, display: seg.type === 'display' });
        if (seg.type === 'display') {
          protectedText += '\n\n' + PH_DISPLAY + index + PH_DISPLAY_END + '\n\n';
        } else {
          protectedText += PH_INLINE + index + PH_INLINE_END;
        }
      }
    }
    return { text: protectedText, formulas: formulas };
  }

  // 行内公式里的分式/根号/求和等按 textstyle 渲染会把分子分母压得很小，
  // 深色模式下看起来像残缺的灰块；这些结构强制按 displaystyle 排版，保证完整可读。
  var INLINE_DISPLAY_RE = /\\(?:d|t)?frac(?![A-Za-z])|\\binom(?![A-Za-z])|\\sqrt(?![A-Za-z])|\\[sS]um(?![A-Za-z])|\\prod(?![A-Za-z])|\\int(?![A-Za-z])|\\lim(?![A-Za-z])/;

  function renderMath(tex, display) {
    var node = document.createElement(display ? 'div' : 'span');
    if (display) node.className = 'display';
    try {
      var source = tex;
      if (!display && INLINE_DISPLAY_RE.test(tex)) source = '\\displaystyle ' + tex;
      if (window.katex && typeof window.katex.render === 'function') {
        window.katex.render(source, node, {
          displayMode: !!display,
          throwOnError: false,
          strict: false,
          trust: false
        });
      } else {
        node.textContent = tex;
      }
    } catch (e) {
      node.className = (node.className ? node.className + ' ' : '') + 'app-inline-error';
      node.textContent = tex;
    }
    return node;
  }

  function appendTextWithFormulas(parent, text, formulas) {
    INLINE_RE.lastIndex = 0;
    var last = 0;
    var m;
    while ((m = INLINE_RE.exec(text)) !== null) {
      if (m.index > last) {
        parent.appendChild(document.createTextNode(text.slice(last, m.index)));
      }
      var index = parseInt(m[1] !== undefined ? m[1] : m[2], 10);
      var formula = formulas[index];
      if (formula) {
        if (m[2] !== undefined) parent.appendChild(renderMath(formula.tex, true));
        else parent.appendChild(renderMath(formula.tex, false));
      }
      last = INLINE_RE.lastIndex;
    }
    if (last < text.length) parent.appendChild(document.createTextNode(text.slice(last)));
  }

  function appendInline(parent, text, formulas) {
    // 轻量加粗：**...**；未闭合的 ** 原样保留为文本。
    var boldRe = /\*\*([\s\S]+?)\*\*/g;
    var last = 0;
    var m;
    while ((m = boldRe.exec(text)) !== null) {
      if (m.index > last) appendTextWithFormulas(parent, text.slice(last, m.index), formulas);
      var strong = document.createElement('strong');
      appendTextWithFormulas(strong, m[1], formulas);
      parent.appendChild(strong);
      last = boldRe.lastIndex;
    }
    if (last < text.length) appendTextWithFormulas(parent, text.slice(last), formulas);
  }

  function displayIndexForLine(line) {
    var match = DISPLAY_ONLY_RE.exec(line);
    return match ? parseInt(match[1], 10) : -1;
  }

  function isBlockBoundary(line) {
    return !line.trim() ||
      displayIndexForLine(line) >= 0 ||
      HEADING_RE.test(line) ||
      UL_RE.test(line) ||
      OL_RE.test(line);
  }

  function buildBlocks(root, text, formulas) {
    root.textContent = '';
    var lines = text.replace(/\r\n/g, '\n').split('\n');
    var i = 0;
    while (i < lines.length) {
      var line = lines[i];
      if (!line.trim()) { i++; continue; }

      var displayIndex = displayIndexForLine(line);
      if (displayIndex >= 0) {
        var formula = formulas[displayIndex];
        if (formula) root.appendChild(renderMath(formula.tex, true));
        i++;
        continue;
      }

      var heading = HEADING_RE.exec(line);
      if (heading) {
        var h3 = document.createElement('h3');
        appendInline(h3, heading[1], formulas);
        root.appendChild(h3);
        i++;
        continue;
      }

      if (UL_RE.test(line)) {
        var ul = document.createElement('ul');
        while (i < lines.length) {
          var ulMatch = UL_RE.exec(lines[i]);
          if (!ulMatch) break;
          var li = document.createElement('li');
          appendInline(li, ulMatch[1], formulas);
          ul.appendChild(li);
          i++;
        }
        root.appendChild(ul);
        continue;
      }

      if (OL_RE.test(line)) {
        var ol = document.createElement('ol');
        // 行间公式会把编号列表切成两段；第二段从原编号继续（如 3、4），
        // 否则每条公式后面的步骤都会重新从 1 开始，读起来像错误编号。
        var firstNumber = parseInt(OL_RE.exec(line)[1], 10);
        if (firstNumber > 1) ol.setAttribute('start', String(firstNumber));
        while (i < lines.length) {
          var olMatch = OL_RE.exec(lines[i]);
          if (!olMatch) break;
          var oli = document.createElement('li');
          appendInline(oli, olMatch[2], formulas);
          ol.appendChild(oli);
          i++;
        }
        root.appendChild(ol);
        continue;
      }

      var p = document.createElement('p');
      var firstLine = true;
      while (i < lines.length && !isBlockBoundary(lines[i])) {
        if (!firstLine) p.appendChild(document.createElement('br'));
        appendInline(p, lines[i], formulas);
        firstLine = false;
        i++;
      }
      root.appendChild(p);
    }
  }

  function report(seq, stable) {
    try {
      var root = document.getElementById('root');
      if (!root || seq !== currentSeq) return;
      var height = Math.ceil(root.getBoundingClientRect().height);
      if (height > 0 && window.PalmMeasure && typeof window.PalmMeasure.onHeight === 'function') {
        window.PalmMeasure.onHeight(seq, height, !!stable);
      }
    } catch (e) { /* 测量失败不影响已渲染内容 */ }
  }

  // 不再用 5 个固定 setTimeout 轮询：首帧一次 rAF → 字体就绪 → ResizeObserver 兜底。
  function scheduleMeasure(seq) {
    var root = document.getElementById('root');
    if (rafHandle) cancelAnimationFrame(rafHandle);
    if (resizeRafHandle) cancelAnimationFrame(resizeRafHandle);
    rafHandle = requestAnimationFrame(function () {
      rafHandle = 0;
      if (seq === currentSeq) report(seq, false);
    });
    if (document.fonts && document.fonts.ready) {
      document.fonts.ready.then(function () {
        if (seq === currentSeq) report(seq, true);
      });
    }
    if (resizeObserver) resizeObserver.disconnect();
    if (window.ResizeObserver && root) {
      resizeObserver = new ResizeObserver(function () {
        if (resizeRafHandle) return;
        resizeRafHandle = requestAnimationFrame(function () {
          resizeRafHandle = 0;
          if (seq === currentSeq) report(seq, true);
        });
      });
      resizeObserver.observe(root);
    }
  }

  function render(payload, seq) {
    var root = document.getElementById('root');
    var seqNumber = typeof seq === 'number' ? seq : (++currentSeq);
    currentSeq = seqNumber;
    try {
      var data = typeof payload === 'string' ? JSON.parse(payload) : payload;
      if (!root) return false;
      root.style.fontSize = (data.fontSize || 15) + 'px';
      root.style.color = data.color || '#000000';
      var protectedDoc = protect(data.text || '');
      buildBlocks(root, protectedDoc.text, protectedDoc.formulas);
      scheduleMeasure(seqNumber);
      return true;
    } catch (e) {
      if (root) root.textContent = String(e);
      scheduleMeasure(seqNumber);
      return false;
    }
  }

  window.__palmRender = render;
  window.render = render;
})();