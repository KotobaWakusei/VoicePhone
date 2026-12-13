/*
 * live2d-glue.js — VocalChat Live2D 胶水层（WebView 内运行）
 *
 * 加载顺序（见 index.html，不可变）：
 *   1. live2dcubismcore.min.js    -> window.Live2DCubismCore（必须先于 cubism4 bundle）
 *   2. pixi.min.js                -> window.PIXI (v6.5.10)
 *   3. pixi-live2d-cubism4.min.js -> window.Live2DModel（cubism4 专用 bundle, 0.4.0）
 *   4. live2d-glue.js             -> window.Live2D = { setEmotion, setSpeaking, isReady, motion }
 *
 * 情感->动作映射、强情感 Param 覆盖、假口型正弦 —— 移植自 MikuChat
 * frontend/src/components/Live2DAvatar.tsx，行为保持一致。
 */
(function () {
  'use strict';

  var MODEL_URL = 'file:///android_asset/live2d/miku/miku_sample_t04.model3.json';

  // 情感 -> 动作组（组名取自 miku_sample_t04.model3.json 的 Motions；其余情感 -> Idle）
  var EMOTION_MOTION = {
    HAPPY: 'Tap',
    MOTIVATED: 'Tap',
    ANGRY: 'Flick',
    SURPRISED: 'FlickUp'
  };

  // 只有强情感才做 Param 级表情覆盖；NORMAL/EMPATHY/POLITE 不覆盖，
  // 避免顶掉动作自带的表情（同 MikuChat 的策略）。
  var EMOTION_PARAMS = {
    HAPPY:     { ParamMouthForm: 1.0, ParamEyeLSmile: 1.0, ParamEyeRSmile: 1.0, ParamCheek: 0.2 },
    MOTIVATED: { ParamCheek: 0.8, ParamMouthForm: 0.5 },
    ANGRY:     { ParamMouthForm: -1.0, ParamBrowLY: -1.0, ParamBrowRY: -1.0 },
    SURPRISED: { ParamBrowLY: 1.0, ParamBrowRY: 1.0, ParamMouthForm: -0.3 }
  };

  var MOTION_PRIORITY_FORCE = 3; // pixi-live2d-display MotionPriority.FORCE

  var app = null;
  var model = null;
  var ready = false;
  var emotion = 'NORMAL';
  var appliedEmotion = '';
  var speaking = false;
  var mouthClock = 0;
  var mouthTrack = [];   // 每 mouthFrameMs 一个 0~1 口型振幅（Kotlin 离线算好下推）
  var mouthFrameMs = 50;

  function byId(id) { return document.getElementById(id); }
  function status(msg) {
    var el = byId('live2d-status');
    if (el) el.textContent = msg || '';
    if (msg) console.warn('[Live2D] ' + msg);
  }

  /* ---------------- 模型装载与布局 ---------------- */

  // 竖屏居中适配：按视口与模型原始尺寸等比缩放，留 10% 边距
  function fitModel() {
    if (!app || !model) return;
    var w = window.innerWidth;
    var h = window.innerHeight;
    var im = model.internalModel || {};
    var ow = im.originalWidth || model.width || 1;
    var oh = im.originalHeight || model.height || 1;
    var s = Math.min(w / ow, h / oh) * 0.9;
    model.scale.set(s);
    model.x = (w - ow * s) / 2;
    model.y = (h - oh * s) / 2;
  }

  function init() {
    var PIXI = window.PIXI;
    var Live2DModel = window.Live2DModel ||
      (window.PIXI && window.PIXI.live2d && window.PIXI.live2d.Live2DModel);
    if (!window.Live2DCubismCore) { status('Cubism Core 未加载'); return; }
    if (!PIXI) { status('PIXI 未加载'); return; }
    if (!Live2DModel) { status('pixi-live2d-display 未加载'); return; }

    var canvas = byId('live2d-canvas');
    app = new PIXI.Application({
      view: canvas,
      backgroundAlpha: 0,           // 透明背景
      antialias: true,
      autoDensity: true,
      resolution: window.devicePixelRatio || 1,
      width: window.innerWidth,
      height: window.innerHeight,
      autoStart: true
    });
    app.stage.interactive = true;   // 整个视口接收交互（拖拽/轻点不局限于模型命中区）

    Live2DModel.from(MODEL_URL, { autoInteract: true })
      .then(function (m) {
        model = m;
        app.stage.addChild(m);
        fitModel();
        bindInteraction(app.stage);
        bindGaze(app.stage);        // M14 视线跟随
        app.ticker.add(onTick);     // 在渲染（LOW 优先级）前、每帧重写覆盖 Param
        ready = true;
        status('');
        applyEmotionMotion(true);   // 装载期间收到的情感在这里补放
      })
      .catch(function (err) {
        console.error('[Live2D] model load error:', err);
        status('模型加载失败: ' + err);
      });
  }

  /* ------------- 每帧覆盖：强情感表情 Param + 说话假口型 ------------- */

  function onTick() {
    if (!model || !model.internalModel || !model.internalModel.coreModel) return;
    var core = model.internalModel.coreModel;

    // M14 视线跟随：先缓动眼球 Param（后写的强情感覆盖不涉及眼球参数，无冲突）
    onGazeTick();

    // 强情感 Param 覆盖：每帧重写，压过动作曲线（同 MikuChat 的 Ticker 方案）
    var ov = EMOTION_PARAMS[emotion];
    if (ov) {
      for (var id in ov) core.setParameterValueById(id, ov[id]);
    }

    // 说话口型：优先用 Kotlin 离线振幅包络驱动；无包络退回双正弦假口型
    if (speaking) {
      mouthClock += (app && app.ticker ? app.ticker.deltaMS : 16);
      var t = mouthClock;
      if (mouthTrack.length > 0) {
        var idx = Math.floor(t / mouthFrameMs);
        var v = idx < mouthTrack.length ? mouthTrack[idx] : 0;
        core.setParameterValueById('ParamMouthOpenY', v);
      } else {
        var v2 = (Math.sin(t * 0.012) + Math.sin(t * 0.025) * 0.3 + 0.8) * 0.5;
        v2 = Math.max(0, Math.min(1, v2));
        if (Math.sin(t * 0.005) < -0.8) v2 *= 0.2;
        core.setParameterValueById('ParamMouthOpenY', v2);
      }
    }
    // 非说话状态不写 ParamMouthOpenY：口型交还给动作（false = 恢复）
  }

  /* ---------------- 动作触发 ---------------- */

  function playGroup(group) {
    if (!ready || !model || typeof model.motion !== 'function' || !group) return false;
    try {
      model.motion(group, undefined, MOTION_PRIORITY_FORCE);
      return true;
    } catch (e) {
      console.warn('[Live2D] motion error:', e);
      return false;
    }
  }

  function applyEmotionMotion(force) {
    if (!force && emotion === appliedEmotion) return; // 同情感重复推送不重启动作
    appliedEmotion = emotion;
    playGroup(EMOTION_MOTION[emotion] || 'Idle');
  }

  // M14 视线跟随（借鉴 Yume Companion Live2D 与 pixi-live2d-display focus 交互）：
  // 指针移动时把归一化坐标写给 ParamEyeBallX/Y（-1..1），每帧向目标缓动；
  // 指针离开/空闲后缓慢回到中心。与拖拽平移共存：拖拽时也自然跟随手指。
  var gazeX = 0, gazeY = 0, gazeTX = 0, gazeTY = 0, lastPointerAt = 0;

  function bindGaze(stage) {
    stage.on('pointermove', function (e) {
      if (!app) return;
      var nx = (e.data.global.x / app.renderer.width) * 2 - 1;   // -1..1
      var ny = (e.data.global.y / app.renderer.height) * 2 - 1;
      gazeTX = Math.max(-1, Math.min(1, nx));
      gazeTY = Math.max(-1, Math.min(1, ny));
      lastPointerAt = performance.now();
    });
    stage.on('pointerleave', function () { lastPointerAt = 0; });
  }

  function onGazeTick() {
    // 3 秒无指针移动：视线目标回中心（角色不再盯着你离开的方向）
    if (performance.now() - lastPointerAt > 3000) { gazeTX = 0; gazeTY = 0; }
    gazeX += (gazeTX - gazeX) * 0.08;   // 指数缓动，动作更柔
    gazeY += (gazeTY - gazeY) * 0.08;
    if (!model || !model.internalModel || !model.internalModel.coreModel) return;
    var core = model.internalModel.coreModel;
    core.setParameterValueById('ParamEyeBallX', gazeX);
    core.setParameterValueById('ParamEyeBallY', gazeY);
  }

  // model3.json 未配置 HitAreas，自带 tap 不生效：轻点画布随机触发一个动作组
  function tapMotion() {
    var groups = ['Tap', 'Flick', 'FlickUp', 'Idle'];
    playGroup(groups[Math.floor(Math.random() * groups.length)]);
  }

  /* ------------- 交互：轻点触发动作，拖拽平移，双指/滚轮缩放 ------------- */
  // 复用 pixi-live2d-display 已注册的 PIXI interaction 事件（pointer 事件在
  // file:// WebView 下与 PIXI 的 touch preventDefault 可能冲突，走 PIXI 事件最稳）。

  var active = {};   // pointerId -> {x,y}
  var dragDist = 0;
  var pinching = false;

  function zoomBy(f) {
    if (!model) return;
    var s = Math.max(0.15, Math.min(4, model.scale.x * f));
    model.scale.set(s);
  }

  function bindInteraction(stage) {
    stage.on('pointerdown', function (e) {
      active[e.data.pointerId] = { x: e.data.global.x, y: e.data.global.y };
      dragDist = 0;
    });
    stage.on('pointermove', function (e) {
      var prev = active[e.data.pointerId];
      if (!prev || !model) return;
      var ids = Object.keys(active);
      if (ids.length >= 2) {
        // 双指捏合缩放：按两点距离比例
        pinching = true;
        dragDist = 999;
        var other = ids[0] === String(e.data.pointerId) ? ids[1] : ids[0];
        var before = Math.hypot(prev.x - active[other].x, prev.y - active[other].y);
        active[e.data.pointerId] = { x: e.data.global.x, y: e.data.global.y };
        var cur = active[e.data.pointerId];
        var after = Math.hypot(cur.x - active[other].x, cur.y - active[other].y);
        if (before > 0) zoomBy(after / before);
      } else {
        // 单指拖拽平移
        var dx = e.data.global.x - prev.x;
        var dy = e.data.global.y - prev.y;
        dragDist += Math.abs(dx) + Math.abs(dy);
        model.x += dx;
        model.y += dy;
        active[e.data.pointerId] = { x: e.data.global.x, y: e.data.global.y };
      }
    });
    function release(e) {
      var wasTap = !pinching && dragDist <= 8;
      delete active[e.data.pointerId];
      if (Object.keys(active).length === 0) {
        if (wasTap) tapMotion();
        dragDist = 0;
        pinching = false;
      }
    }
    stage.on('pointerup', release);
    stage.on('pointerupoutside', release);
    stage.on('pointercancel', function (e) { delete active[e.data.pointerId]; });
  }

  /* ---------------- 对外接口（Kotlin evaluateJavascript 调用） ---------------- */

  window.Live2D = {
    /** 情感推送：HAPPY/MOTIVATED -> Tap、ANGRY -> Flick、SURPRISED -> FlickUp、其余 -> Idle */
    setEmotion: function (name) {
      var n = String(name == null ? '' : name).toUpperCase().replace(/[^A-Z_]/g, '');
      if (!n) n = 'NORMAL';
      emotion = n;
      applyEmotionMotion(false);
    },
    /** 说话开关：true=写 ParamMouthOpenY（有包络按包络，无则假正弦）；false=停写，口型交还动作 */
    setSpeaking: function (v) {
      speaking = !!v;
      if (!speaking) mouthClock = 0;
    },
    /** 真实口型包络：amps=[0..1] 逐帧，frameMs=帧长毫秒；setSpeaking(true) 时按时间索引驱动 */
    setMouthTrack: function (amps, frameMs) {
      mouthTrack = Array.isArray(amps) ? amps : [];
      mouthFrameMs = (typeof frameMs === 'number' && frameMs > 0) ? frameMs : 50;
      if (!speaking) mouthClock = 0;
    },
    isReady: function () { return ready; },
    /** 调试用：手动触发动作组，如 Live2D.motion('Tap') */
    motion: function (group) { playGroup(String(group || '')); }
  };

  /* ---------------- 启动与自适应 ---------------- */

  window.addEventListener('error', function (ev) {
    if (ev && ev.message) status('错误: ' + ev.message);
  });
  window.addEventListener('resize', function () {
    if (!app) return;
    app.renderer.resize(window.innerWidth, window.innerHeight);
    fitModel(); // 旋转/分屏后重新居中（用户拖拽偏移会重置）
  });

  init();
})();
