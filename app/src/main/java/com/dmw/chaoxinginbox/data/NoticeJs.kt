package com.dmw.chaoxinginbox.data

/**
 * 注入收件箱页面的 JS：读取服务端渲染的通知列表 DOM，回传给原生层。
 *
 * v1.14.3：列表 DOM 里没有截止时间，所以读完列表后对每条通知批量请求同源的
 * `.../getNoticeDetail` 接口，从 `msg.content` 正文里解析「结束时间 / 截止时间」，
 * 合并成 deadlineMs（epoch 毫秒）后一次性回传。
 *
 * v1.16.5：回传结构改成 `{items, hasMore, total}`，把「还有没有下一页」的判断
 * 从第二次 evaluateJavascript（HAS_MORE）挪进同一次返回里，省一次往返，也避免
 * 两次调用之间页面刚好在重排导致结论不一致。
 * 详情请求改为**限流 6 并发 + 单条 6 秒超时**：此前是一次性 `Promise.all`
 * 把整页条目全发出去，通知累积到上百条时会同时打出一百多个请求，容易被风控掐掉。
 *
 * 兼容性：ES2017 语法，不用可选链 / 模板字符串，适配 Android 8+ 的 WebView。
 */
object NoticeJs {

    /**
     * 轮询等待列表出现（最多约 10 秒）→ 批量补截止时间 → 通过 AndroidBridge.onResult(json) 回传。
     * 若被重定向到登录页，回传 "LOGIN_REQUIRED" 让原生层重新登录。
     *
     * 逐条请求详情最多等 30 秒（[guard]），到点无论补齐多少都先回传，避免整页卡住。
     */
    const val COLLECT_AND_REPORT = """
    (function(){
      if (location.href.indexOf('passport2.chaoxing.com/login') >= 0) {
        try { AndroidBridge.onResult('LOGIN_REQUIRED'); } catch(e){}
        return;
      }
      // 同一页面重复注入（翻页 / 重试）时不重入；详情结果按 id 缓存，
      // 第二次跑「加载更多」只会请求新增那几条
      if (window.__noticeBusy) return;
      window.__noticeBusy = true;
      var cache = window.__noticeCache || (window.__noticeCache = {});
      var reported = false;
      var items = [];
      function report(x){
        if (reported) return;
        reported = true;
        window.__noticeBusy = false;
        try { AndroidBridge.onResult(x); } catch(e){}
      }
      // 还有没有下一页：底部「加载更多」入口是否可见
      function hasMore(){
        var e = document.querySelector('.loadMore');
        if (!e) return 0;
        var cs = getComputedStyle(e);
        if (cs.display === 'none' || cs.visibility === 'hidden') return 0;
        return 1;
      }
      function reportList(){
        var more = 0;
        try { more = hasMore(); } catch(e){}
        report(JSON.stringify({
          items: items,
          hasMore: more,
          total: document.querySelectorAll('li.dataBody_item').length
        }));
      }
      var guard = setTimeout(function(){
        try { if (!items.length) items = collect(); } catch(e){}
        reportList();
      }, 30000);

      function collect(){
        var lis = document.querySelectorAll('li.dataBody_item');
        var out = [];
        for (var i=0;i<lis.length;i++){
          var li = lis[i];
          var t = function(s){ var e = li.querySelector(s); return e ? (e.innerText||'').trim() : ''; };
          var dot = li.querySelector('.redDot');
          var open = li.querySelector('.openNotice');
          out.push({
            id: li.getAttribute('data-id') || '',
            title: t('.notice_title'),
            time: t('.notice_time'),
            sender: t('.receiverName'),
            receiverText: t('.receiver'),
            unread: dot ? (dot.style.opacity !== '0') : false,
            detailUrl: open ? (open.getAttribute('data-url') || '') : '',
            deadlineMs: 0,
            deadlineRaw: ''
          });
        }
        return out;
      }

      // 北京时间 → UTC epoch 毫秒（h-8 由 Date.UTC 自动借位处理跨日）
      function ts(y, mo, d, h, mi){ return Date.UTC(y, mo-1, d, h-8, mi, 0); }
      function mk(Y, MO, D, H, MI, raw){ return { ms: ts(Y,MO,D,H,MI), raw: raw }; }

      function parseDeadline(content, year){
        var s = String(content||'').replace(/<[^>]+>/g, ' ').replace(/\r/g, ' ');
        var m;
        // A. 结束时间：2026-11-12 14:28（作业 / 考试通知最常见）
        m = s.match(/结束时间[：:]\s*(\d{4})-(\d{1,2})-(\d{1,2})\s+(\d{1,2}):(\d{2})/);
        if (m) return mk(+m[1],+m[2],+m[3],+m[4],+m[5], m[1]+'-'+m[2]+'-'+m[3]+' '+m[4]+':'+m[5]);
        // B. 截止时间：2026-11-12 14:28
        m = s.match(/截止时间[：:]\s*(\d{4})-(\d{1,2})-(\d{1,2})\s+(\d{1,2}):(\d{2})/);
        if (m) return mk(+m[1],+m[2],+m[3],+m[4],+m[5], m[1]+'-'+m[2]+'-'+m[3]+' '+m[4]+':'+m[5]);
        // C. 区间写法「至 2026-11-08 16:30」（带年份）
        m = s.match(/至\s*(\d{4})-(\d{1,2})-(\d{1,2})\s+(\d{1,2}):(\d{2})/);
        if (m) return mk(+m[1],+m[2],+m[3],+m[4],+m[5], m[1]+'-'+m[2]+'-'+m[3]+' '+m[4]+':'+m[5]);
        // D. 「考试时间：11-08 15:00 至 11-08 16:30」这类无年份写法，用通知发送年补全
        if (/考试时间|结束时间|截止时间|开始时间/.test(s)) {
          m = s.match(/至\s*(\d{1,2})-(\d{1,2})\s+(\d{1,2}):(\d{2})/);
          if (m) return mk(year, +m[1],+m[2],+m[3],+m[4], year+'-'+m[1]+'-'+m[2]+' '+m[3]+':'+m[4]);
        }
        return null;
      }

      // /pc/notice/xxx/detail?sendTag=0 → /pc/notice/xxx/getNoticeDetail?sendTag=0&_=ts
      function detailApi(d){
        var u = d;
        var p = u.indexOf('/detail');
        if (p >= 0) u = u.substring(0, p) + '/getNoticeDetail' + u.substring(p + 7);
        if (u.charAt(0) === '/') u = location.origin + u;
        return u + (u.indexOf('?') >= 0 ? '&' : '?') + '_=' + Date.now();
      }

      // 单条超时：接口偶发挂住，不能让一个请求拖死整页
      function fetchText(url, ms){
        return new Promise(function(resolve){
          var done = false;
          var t = setTimeout(function(){ if (!done) { done = true; resolve(''); } }, ms);
          fetch(url, { credentials: 'include' })
            .then(function(r){ return r.text(); })
            .then(function(txt){ if (!done) { done = true; clearTimeout(t); resolve(txt); } })
            .catch(function(){ if (!done) { done = true; clearTimeout(t); resolve(''); } });
        });
      }

      function fetchOne(it){
        if (!it.detailUrl) return Promise.resolve({ ms: 0, raw: '' });
        if (cache[it.id]) return Promise.resolve(cache[it.id]);
        return fetchText(detailApi(it.detailUrl), 6000).then(function(txt){
          var o;
          try { o = JSON.parse(txt); } catch(e){ return { ms: 0, raw: '' }; }
          var msg = (o && o.msg) ? o.msg : {};
          var y = parseInt(String(msg.ftime || msg.sendTime || '').substring(0,4), 10);
          if (!y) y = new Date().getFullYear();
          var p = parseDeadline(msg.content, y);
          var v = p ? p : { ms: 0, raw: '' };
          if (it.id) cache[it.id] = v;
          return v;
        });
      }

      // n 路流水线：任何时刻最多 limit 个请求在飞，完成一个补一个
      function runLimited(list, limit, fn){
        var i = 0;
        function next(){
          if (i >= list.length) return Promise.resolve();
          var idx = i++;
          return Promise.resolve(fn(list[idx], idx)).then(next, next);
        }
        var starters = [];
        var n = Math.min(limit, list.length);
        for (var k = 0; k < n; k++) starters.push(next());
        return Promise.all(starters);
      }

      function run(){
        try { items = collect(); } catch(e){ items = []; }
        if (items.length === 0) { clearTimeout(guard); reportList(); return; }
        runLimited(items, 6, function(it, idx){
          return fetchOne(it).then(function(v){
            var x = v || { ms: 0, raw: '' };
            items[idx].deadlineMs = x.ms || 0;
            items[idx].deadlineRaw = x.raw || '';
          });
        }).then(function(){ clearTimeout(guard); reportList(); })
          .catch(function(){ clearTimeout(guard); reportList(); });
      }

      var tries = 0;
      function check(){
        if (document.querySelectorAll('li.dataBody_item').length > 0 || tries >= 40) {
          run();
        } else {
          tries++;
          setTimeout(check, 250);
        }
      }
      check();
    })()
    """

    /**
     * 点一次「加载更多」。
     *
     * 返回 `'1'` 表示点到了、`'0'` 表示没有入口（已经到底）。
     * 先滚到页面底部再点：有的版本是滚动到底自动加载，不滚到底 `loadText`
     * 根本不在视口里，`click()` 会被浏览器的可见性优化吞掉。
     */
    const val LOAD_MORE = """
    (function(){
      var box = document.querySelector('.loadMore');
      var e = document.querySelector('.loadMore .loadText') || document.querySelector('.loadMore a');
      if (!box && !e) return '0';
      try {
        if (box) {
          var cs = getComputedStyle(box);
          if (cs.display === 'none' || cs.visibility === 'hidden') return '0';
        }
      } catch(err){}
      try { window.scrollTo(0, document.body.scrollHeight); } catch(err){}
      if (e) { try { e.click(); } catch(err){} }
      return '1';
    })()
    """

    /** 判断是否还有「加载更多」入口（保留给需要单独询问的场景） */
    const val HAS_MORE = """
    (function(){
      var e = document.querySelector('.loadMore');
      if (!e) return '0';
      return (getComputedStyle(e).display !== 'none') ? '1' : '0';
    })()
    """
}
