package com.dmw.chaoxinginbox.data

/**
 * 注入课程列表页（mooc2-ans.chaoxing.com 域）的 JS。
 *
 * 流程：等待异步课程卡片渲染 → 读取 div.course 得到课程清单 → 对每门课同源 fetch
 * /mooc2-ans/mycourse/studentcourse?courseid=…&clazzid=…&cpi=…
 * → DOMParser 解析章节任务点完成情况 → 一次性回传全部课程数据。
 *
 * 实测（2026-11-08）：studentcourse 页面无需 stuenc / t 签名参数，仅靠 Cookie；
 * 顶部 .xs_head_name 的 "Tasks Completed: X/Y" 是权威统计，
 * .chapter_item 里 .catalog_task 描述每个小节任务点的完成情况。
 * 该口径比课程卡片 Progress 完整：21 门课中 12 门有任务点，列表卡片只显示 5 门。
 *
 * 【v1.2.1 修复】课程列表由页面脚本 ajaxGetCourseList() 请求 /visit/courselistdata
 * 后异步插入 DOM。实测 onPageFinished 触发时 div.course 数量为 0，约 0.5s 后才有 21 个。
 * 旧版在 onPageFinished 立即读 DOM，得到空数组，界面因此显示 0/0「暂未获取到章节任务点」。
 * 因此这里必须先轮询等待课程卡片就绪（最多 18s），再开始 fetch；等不到则回传可诊断的错误。
 * 课程参数优先取卡片内隐藏 input（courseId / clazzId / curPersonId），href 仅作兜底，
 * 避免链接结构改版导致全部课程被跳过。
 *
 * 注意：为兼容 Android 8 的 WebView，不使用可选链 ?. 等新语法，且避免 Kotlin 字符串模板 ${}。
 */
object ChapterJs {

    const val COLLECT_ALL = """
    (function(){
      if (window.__chapterRunning) return;
      window.__chapterRunning = true;
      function report(x){ try { AndroidChapter.onResult(x); } catch(e){} }
      function err(msg){ report('ERR:' + msg); }
      if (location.href.indexOf('passport2.chaoxing.com/login') >= 0) {
        report('LOGIN_REQUIRED');
        return;
      }
      function txt(e){ return e ? (e.innerText || '') : ''; }
      function attr(e, n){ return e ? (e.getAttribute(n) || '') : ''; }
      function val(e){ return e ? (e.value || '') : ''; }
      // 学习通页面上的时间一律按北京时间解释，转成 epoch 毫秒给原生层
      function scanDate(s){
        if (!s) return 0;
        var m = String(s).match(/(\d{4})\s*[-/年.]\s*(\d{1,2})\s*[-/月.]\s*(\d{1,2})\s*日?(?:\s*(\d{1,2})\s*[:：]\s*(\d{2}))?/);
        if (!m) return 0;
        var y = parseInt(m[1], 10), mo = parseInt(m[2], 10), d = parseInt(m[3], 10);
        var h = m[4] ? parseInt(m[4], 10) : 23;
        var mi = m[5] ? parseInt(m[5], 10) : 59;
        if (!(mo >= 1 && mo <= 12 && d >= 1 && d <= 31 && h >= 0 && h <= 23 && mi >= 0 && mi <= 59)) return 0;
        return Date.UTC(y, mo - 1, d, h - 8, mi, 0);
      }
      function msOf(v){
        if (!v) return 0;
        var t = String(v).replace(/^\s+|\s+$/g, '');
        if (/^\d{13}$/.test(t)) return parseInt(t, 10);
        if (/^\d{10}$/.test(t)) return parseInt(t, 10) * 1000;
        return scanDate(t);
      }
      /**
       * 找这一节的截止时间。
       * 只认三类来源，避免把「课程开放时间」「通知发布时间」当成截止时间：
       *   1) data-endtime / data-deadline 之类的属性；
       *   2) 名字里带 end / deadline / close / expire 的隐藏 input；
       *   3) 文本里明确写着「截止 / 截至 / 结束」紧跟的日期。
       * deep=false 时只看属性，不读正文（章节点会包含整章内容，读了会张冠李戴）
       */
      function deadlineOf(el, task, deep){
        if (!el) return 0;
        var keys = ['data-endtime','data-end-time','data-deadline','data-enddate','data-closetime','data-deadlinetime'];
        for (var i = 0; i < keys.length; i++){
          var v = el.getAttribute(keys[i]);
          if (!v) continue;
          var ms0 = msOf(v);
          if (ms0 > 0) return ms0;
        }
        var ins = el.querySelectorAll ? el.querySelectorAll('input') : [];
        for (var k = 0; k < ins.length; k++){
          var nm = (ins[k].className || '') + ' ' + (ins[k].name || '') + ' ' + (ins[k].id || '');
          if (!/end|deadline|clos|expire/i.test(nm)) continue;
          var ms1 = msOf(ins[k].value);
          if (ms1 > 0) return ms1;
        }
        if (!deep) return 0;
        var raw = (el.getAttribute('title') || '') + '|' + (el.textContent || '') + '|' +
          (task ? ((task.getAttribute('title') || '') + '|' + (task.textContent || '')) : '');
        var m = raw.match(/(?:截止|截至|结束)[^0-9]{0,8}(\d{4}\s*[-/年.]\s*\d{1,2}\s*[-/月.]\s*\d{1,2}\s*日?(?:\s*\d{1,2}\s*[:：]\s*\d{2})?)/);
        if (m) return scanDate(m[1]);
        return 0;
      }
      function query(href, key){
        var m = href.match(new RegExp('[?&]' + key + '=([^&]+)'));
        return m ? m[1] : '';
      }
      function waitReady(cb){
        var n = 0;
        (function poll(){
          var cards = [].slice.call(document.querySelectorAll('div.course'));
          if (cards.length > 0) { cb(cards); return; }
          n++;
          if (n >= 60) {
            var href = location.href;
            var rs = document.readyState;
            var len = document.body ? document.body.innerHTML.length : -1;
            err('课程列表加载超时（' + rs + '，页面长度 ' + len + '，' + href + '）');
            return;
          }
          setTimeout(poll, 300);
        })();
      }
      async function run(cards){
        var courses = [];
        for (var k = 0; k < cards.length; k++){
          var c = cards[k];
          var a = c.querySelector('a[href*=courseid]');
          var h = a ? (a.getAttribute('href') || '') : '';
          var nm = c.querySelector('.course-name');
          var cid = (c.id || '').replace(/^c_/, '');
          var courseid = val(c.querySelector('input.courseId')) || query(h, 'courseid');
          var clazzid = val(c.querySelector('input.clazzId')) || query(h, 'clazzid');
          var cpi = val(c.querySelector('input.curPersonId')) || query(h, 'cpi');
          if (!courseid || !clazzid) continue;
          if (!cid) cid = courseid;
          courses.push({ id: cid, name: txt(nm).trim(), courseid: courseid, clazzid: clazzid, cpi: cpi });
        }
        if (courses.length === 0) {
          err('未识别到课程参数（课程卡片已出现但缺少 courseId/clazzId），请检查页面是否改版');
          return;
        }
        var out = [];
        for (var i = 0; i < courses.length; i++){
          var co = courses[i];
          try {
            var u = 'https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/studentcourse?courseid=' + co.courseid + '&clazzid=' + co.clazzid + '&cpi=' + co.cpi;
            var r = await fetch(u, { credentials: 'include' });
            var html = await r.text();
            var d = new DOMParser().parseFromString(html, 'text/html');
            var headEl = d.querySelector('.xs_head_name');
            var head = txt(headEl).replace(/\s+/g, ' ');
            var mm = head.match(/(\d+)\s*\/\s*(\d+)/);
            var completed = mm ? parseInt(mm[1]) : 0;
            var total = mm ? parseInt(mm[2]) : 0;
            var chapters = [], cur = null, chapterDl = 0;
            var its = [].slice.call(d.querySelectorAll('.chapter_item'));
            for (var j = 0; j < its.length; j++){
              var it = its[j];
              var big = it.querySelector('.catalog_num em');
              if (big){
                var nameEl = it.querySelector('.catalog_name span[title]');
                cur = { num: txt(big).trim(), name: attr(nameEl, 'title'), items: [], unfinished: 0, jobTotal: 0, completedSections: 0 };
                chapters.push(cur);
                // 整章统一的截止时间（有的课设在章上），小节没写自己的就继承它
                chapterDl = deadlineOf(it, null, false);
                continue;
              }
              var sbar = it.querySelector('.catalog_sbar');
              if (!sbar || !cur) continue;
              var task = it.querySelector('.catalog_task');
              var status = 'unknown', jt = 0, un = 0;
              if (task){
                var jc = task.querySelector('input.knowledgeJobCount');
                var pts = task.querySelector('.catalog_points_yi');
                var doneEl = task.querySelector('.catalog_state.icon_yiwanc');
                if (jc){
                  jt = parseInt(jc.value) || 0;
                  un = pts ? (parseInt(txt(pts)) || 0) : 0;
                  status = un > 0 ? 'unfinished' : 'done';
                } else if (doneEl){ status = 'completed'; }
                else if (pts){ status = 'done'; }
              }
              var ownDl = deadlineOf(it, task, true);
              cur.items.push({ num: txt(sbar).trim(), name: attr(it, 'title'), status: status, jobTotal: jt, unfinished: un, deadlineMs: ownDl > 0 ? ownDl : chapterDl });
              cur.unfinished += un;
              cur.jobTotal += jt;
              if (status === 'completed' || status === 'done') cur.completedSections++;
            }
            var sections = 0;
            for (var z = 0; z < chapters.length; z++) sections += chapters[z].items.length;
            out.push({ id: co.id, name: co.name, courseid: co.courseid, clazzid: co.clazzid, cpi: co.cpi,
              completed: completed, total: total, percent: total > 0 ? Math.round(completed * 100 / total) : 0,
              chapterCount: chapters.length, sectionCount: sections, chapters: chapters, ok: true });
          } catch(e){
            out.push({ id: co.id, name: co.name, ok: false, error: String(e) });
          }
          try { AndroidChapter.onProgress(i + 1, courses.length); } catch(e){}
        }
        report(JSON.stringify(out));
      }
      try {
        waitReady(function(cards){
          run(cards).catch(function(e){ err('抓取异常：' + String(e)); });
        });
      } catch(e){ err('脚本异常：' + String(e)); }
    })()
    """
}
