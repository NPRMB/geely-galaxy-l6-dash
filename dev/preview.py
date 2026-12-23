import http.server
import io
import json
import mimetypes
import re
import shutil
import socketserver
import sys
import zipfile
from pathlib import Path
from urllib.parse import parse_qs, urlparse

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / 'assets'
DEV = ROOT / 'dev'
THEMES_DIR = DEV / 'themes'
THEMES_DIR.mkdir(parents=True, exist_ok=True)
CFG_FILE = DEV / 'cluster_config.json'
PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8765

DEFAULT_CFG = {
    'activeThemeId': 'builtin_geely_3dial',
    'displayId': 1, 'x': 0, 'y': 0, 'w': 1920, 'h': 532,
    'autoStart': False, 'leftSlot': 'tpms_flow',
    'selfTestOnStart': True, 'nightAutoDim': True,
    'keyBind': 'none', 'keyLongPressMs': 1000,
    'blindSpotEnabled': False, 'bsLeftTurn': True, 'bsRightTurn': True,
    'bsHazard': False, 'bsReverse': False, 'bsDelaySec': 2
}

def load_cfg():
    cfg = dict(DEFAULT_CFG)
    if CFG_FILE.exists():
        try:
            cfg.update(json.loads(CFG_FILE.read_text(encoding='utf-8')))
        except Exception:
            pass
    return cfg

def save_cfg(data):
    cfg = dict(DEFAULT_CFG)
    cfg.update(data or {})
    CFG_FILE.write_text(json.dumps(cfg, ensure_ascii=False, indent=2), encoding='utf-8')
    return cfg

def list_themes():
    active = load_cfg().get('activeThemeId', 'builtin_geely_3dial')
    out = [{
        'id': 'builtin_geely_3dial',
        'name': 'GEELY 碳纤三联混动',
        'desc': '0-210km/h · 6000转红线 · 晨曦白L6实车左翼',
        'ratio': '1920×532 · 内置',
        'builtin': True,
        'active': active == 'builtin_geely_3dial',
        'previewPath': 'ui-cluster.html'
    }, {
        'id': 'builtin_l6_rear',
        'name': '银河 L6 智驾车尾',
        'desc': '晨曦白实车车尾 · 实时刹车/转向/尾灯 · 极简流光车道',
        'ratio': '1920×532 · 内置',
        'builtin': True,
        'active': active == 'builtin_l6_rear',
        'previewPath': 'ui-cluster-l6rear.html'
    }]
    for p in sorted(THEMES_DIR.iterdir(), key=lambda x: x.name):
        if p.is_file() and p.suffix.lower() in ('.html', '.htm'):
            tid = 'ext_' + p.stem
            out.append({
                'id': tid, 'name': p.stem,
                'desc': f'外部导入单页仪表 ({p.name})',
                'ratio': '自定义 · 外部导入',
                'builtin': False, 'active': active == tid,
                'previewPath': f'themes/{p.name}'
            })
        elif p.is_dir() and (p / 'index.html').exists():
            tid = 'ext_' + p.name
            meta = {}
            mf = p / 'theme.json'
            if mf.exists():
                try: meta = json.loads(mf.read_text(encoding='utf-8'))
                except Exception: pass
            out.append({
                'id': tid, 'name': meta.get('name', p.name),
                'desc': meta.get('desc', f'外部导入主题包 ({p.name})'),
                'ratio': meta.get('ratio', '自定义 · 主题包'),
                'builtin': False, 'active': active == tid,
                'previewPath': f'themes/{p.name}/index.html'
            })
    return out

def import_theme(filename, data):
    clean = re.sub(r'[^a-zA-Z0-9._\-\u4e00-\u9fa5]', '_', Path(filename).name) or 'custom_theme.html'
    low = clean.lower()
    if low.endswith('.zip'):
        stem = Path(clean).stem
        out_dir = THEMES_DIR / stem
        if out_dir.exists(): shutil.rmtree(out_dir)
        out_dir.mkdir(parents=True, exist_ok=True)
        found = False
        with zipfile.ZipFile(io.BytesIO(data)) as zf:
            for info in zf.infolist():
                ename = info.filename.replace('\\', '/')
                if '..' in ename or ename.startswith('/'): continue
                dest = out_dir / ename
                if info.is_dir():
                    dest.mkdir(parents=True, exist_ok=True)
                else:
                    dest.parent.mkdir(parents=True, exist_ok=True)
                    dest.write_bytes(zf.read(info))
                    if ename.lower() == 'index.html': found = True
        if not found:
            for f in out_dir.iterdir():
                if f.is_file() and f.suffix.lower() in ('.html', '.htm'):
                    f.rename(out_dir / 'index.html')
                    found = True
                    break
        if not found:
            shutil.rmtree(out_dir, ignore_errors=True)
            raise ValueError('ZIP 包内未找到 index.html')
        return 'ext_' + stem
    elif low.endswith(('.html', '.htm')):
        stem = Path(clean).stem
        (THEMES_DIR / f'{stem}.html').write_bytes(data)
        return 'ext_' + stem
    raise ValueError('仅支持 .html 或 .zip 主题包')

def delete_theme(tid):
    if not tid or tid in ('builtin_geely_3dial', 'builtin_l6_rear'): return False
    raw = tid[4:] if tid.startswith('ext_') else tid
    ok = False
    for suf in ('.html', '.htm'):
        f = THEMES_DIR / (raw + suf)
        if f.exists(): f.unlink(); ok = True
    d = THEMES_DIR / raw
    if d.exists() and d.is_dir(): shutil.rmtree(d); ok = True
    cfg = load_cfg()
    if cfg.get('activeThemeId') == tid:
        cfg['activeThemeId'] = 'builtin_geely_3dial'
        save_cfg(cfg)
    return ok

UPLOAD_HTML = """<!DOCTYPE html><html lang='zh-Hans'><head><meta charset='UTF-8'><title>G733 局域网仪表主题上传</title>
<style>body{margin:0;padding:24px;background:#0a0d10;color:#eef1f5;font-family:system-ui,sans-serif;max-width:560px;margin:0 auto}
.drop{margin:20px 0;padding:36px 20px;border:1px dashed rgba(238,242,247,.25);border-radius:14px;background:#13171c;text-align:center}
button{margin-top:16px;height:40px;padding:0 20px;border-radius:8px;border:none;background:#eef1f5;color:#0a0d10;font-size:14px;font-weight:600;cursor:pointer}
#msg{margin-top:14px;font-size:13px;color:#34c77b;white-space:pre-wrap}</style></head>
<body><h2>G733 仪表主题无线上传（本地预览器）</h2><div class='drop'><input id='f' type='file' accept='.html,.htm,.zip'><br>
<button onclick='up()'>上传并导入</button><div id='msg'></div></div>
<script>async function up(){const f=document.getElementById('f').files[0];if(!f)return;
const r=await fetch('/api/themes/import?name='+encodeURIComponent(f.name),{method:'POST',body:f});
document.getElementById('msg').textContent=await r.text();}</script></body></html>"""

mimetypes.add_type('image/webp', '.webp')

PREVIEW_SHELL_HTML = r"""<!DOCTYPE html>
<html lang="zh-Hans">
<head>
<meta charset="UTF-8">
<title>银河 L6 · G733 真实比例双屏预览器</title>
<style>
  :root {
    --bg: #0b0d10;
    --surface: #12151a;
    --raised: #1a1f26;
    --hairline: rgba(238, 242, 247, 0.09);
    --text-1: #eef1f5;
    --text-2: #9ba4b0;
    --text-3: #687280;
  }
  * { box-sizing: border-box; margin: 0; padding: 0; }
  html, body {
    width: 100%; height: 100%; overflow: hidden;
    background: var(--bg); color: var(--text-1);
    font-family: "Noto Sans SC", "PingFang SC", "Microsoft YaHei", sans-serif;
    display: flex;
  }
  .stage {
    flex: 1; min-width: 0; height: 100%;
    display: flex; flex-direction: column; align-items: center;
    padding: 16px 24px 20px; gap: 14px; overflow: hidden;
  }
  .view-bar {
    display: flex; align-items: center; gap: 8px; flex-shrink: 0;
  }
  .vbtn {
    height: 36px; padding: 0 16px; border-radius: 8px;
    background: var(--surface); border: 1px solid var(--hairline);
    color: var(--text-2); font-size: 13px; font-weight: 500; cursor: pointer;
  }
  .vbtn.on { background: var(--text-1); color: #0b0d10; border-color: var(--text-1); font-weight: 600; }
  .scale-tag {
    margin-left: 8px; font-family: ui-monospace, Consolas, monospace;
    font-size: 12px; color: var(--text-3);
  }

  .viewport-host {
    flex: 1; min-height: 0; width: 100%;
    display: flex; align-items: center; justify-content: center;
    overflow: hidden;
  }
  .device-outer {
    position: relative; overflow: hidden; border-radius: 14px;
    border: 1px solid rgba(238,242,247,0.16);
    box-shadow: 0 24px 64px rgba(0,0,0,0.65);
    background: #0c0f12;
  }
  .device-inner {
    position: absolute; top: 0; left: 0;
    transform-origin: top left;
  }
  .device-inner.overlay-bg {
    background: url('/bg/screen_main.png') center/cover no-repeat;
  }
  iframe { border: none; display: block; background: transparent; }

  .panel {
    width: 320px; flex-shrink: 0; height: 100%;
    background: var(--surface); border-left: 1px solid var(--hairline);
    padding: 20px; overflow-y: auto; display: flex; flex-direction: column; gap: 16px;
  }
  .panel h2 { font-size: 16px; font-weight: 600; color: var(--text-1); }
  .panel h3 { font-size: 12px; font-weight: 500; color: var(--text-3); margin-bottom: 8px; }
  .presets { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; }
  .pbtn {
    height: 34px; padding: 0 10px; border-radius: 8px;
    background: var(--raised); border: 1px solid var(--hairline);
    color: var(--text-1); font-size: 12px; font-weight: 500; cursor: pointer;
  }
  .pbtn:hover { border-color: rgba(238,242,247,0.3); }
  .pbtn.on { background: var(--text-1); color: #0b0d10; border-color: var(--text-1); font-weight: 600; }
  .modes4 { display: grid; grid-template-columns: repeat(4, 1fr); gap: 6px; }
  .slots3 { display: grid; grid-template-columns: repeat(3, 1fr); gap: 6px; }
  .lamps5 { display: grid; grid-template-columns: repeat(5, 1fr); gap: 5px; }
  .lbtn {
    height: 28px; padding: 0 4px; border-radius: 6px;
    background: var(--raised); border: 1px solid var(--hairline);
    color: var(--text-2); font-size: 11px; cursor: pointer;
  }
  .lbtn.on { background: #22c55e; color: #08120a; border-color: #22c55e; font-weight: 600; }
  .lbtn.on.blue { background: #3b82f6; color: #fff; border-color: #3b82f6; }
  .lbtn.on.amber { background: #f59e0b; color: #160e02; border-color: #f59e0b; }
  .lbtn.on.red { background: #ef4444; color: #fff; border-color: #ef4444; }
  .ctrl { display: flex; flex-direction: column; gap: 6px; }
  .ctrl-head { display: flex; justify-content: space-between; font-size: 13px; color: var(--text-2); }
  .ctrl-val { color: var(--text-1); font-family: ui-monospace, Consolas, monospace; font-weight: 600; }
  input[type=range] { width: 100%; accent-color: #eef1f5; }
  select {
    height: 36px; padding: 0 10px; border-radius: 8px;
    background: var(--raised); color: var(--text-1);
    border: 1px solid var(--hairline); font-size: 13px;
  }
  .tip { font-size: 12px; color: var(--text-3); line-height: 1.6; }
</style>
</head>
<body>
  <div class="stage">
    <div class="view-bar">
      <button class="vbtn on" data-mode="main">中控主屏 (1440×1784)</button>
      <button class="vbtn" data-mode="overlay">桌面悬浮条 (叠实车 1440×1920)</button>
      <button class="vbtn" data-mode="cluster">三联仪表 (1920×532)</button>
      <button class="vbtn" data-mode="cluster_rear">智驾车尾 (1920×532)</button>
      <span id="scaleTag" class="scale-tag"></span>
    </div>
    <div id="vpHost" class="viewport-host">
      <div id="devOuter" class="device-outer">
        <div id="devInner" class="device-inner">
          <iframe id="previewFrame" src="/ui-main.html"></iframe>
        </div>
      </div>
    </div>
  </div>

  <aside class="panel">
    <h2>G733 实车模拟驾驶台</h2>
    <div>
      <h3>典型 3DHT 工况预设</h3>
      <div class="presets">
        <button class="pbtn" onclick="applyPreset('idle')">驻车待机 P</button>
        <button class="pbtn" onclick="applyPreset('rev')">倒车行驶 R</button>
        <button class="pbtn" onclick="applyPreset('ev')">纯电巡航 D1</button>
        <button class="pbtn" onclick="applyPreset('eng_d2')">发动机直驱 D2</button>
        <button class="pbtn" onclick="applyPreset('eng_chg')">直驱充电 D2</button>
        <button class="pbtn" onclick="applyPreset('boost_d3')">油电并联 D3</button>
        <button class="pbtn" onclick="applyPreset('series')">串联增程 D1</button>
        <button class="pbtn" onclick="applyPreset('regen')">动能回收 D2</button>
        <button class="pbtn" onclick="applyPreset('park_gen')">驻车发电 P</button>
        <button class="pbtn" onclick="applyPreset('charge')">插枪慢充 P</button>
      </div>
    </div>

    <div class="ctrl">
      <div class="ctrl-head"><span>能量流模式 (0x21401DA4)</span><span id="vFlow" class="ctrl-val">2</span></div>
      <select id="sFlow">
        <option value="0">0 · 未就绪 / 休眠</option>
        <option value="1">1 · 插枪充电中</option>
        <option value="2" selected>2 · 油电并联驱动</option>
        <option value="3">3 · 油电并联 + 发电</option>
        <option value="4">4 · 发动机直驱</option>
        <option value="5">5 · 发动机直驱 + 充电</option>
        <option value="6">6 · 纯电驱动</option>
        <option value="7">7 · 静止・待机</option>
        <option value="8">8 · 静止・发动机怠速</option>
        <option value="9">9 · 静止・驻车发电</option>
        <option value="10">10 · 纯电动能回收</option>
        <option value="11">11 · 动能回收 (着车)</option>
        <option value="12">12 · 动能回收 + 发电</option>
        <option value="13">13 · 滑行中</option>
        <option value="14">14 · 串联增程</option>
        <option value="15">15 · 纯电驱动 + 暖机</option>
      </select>
    </div>

    <div class="ctrl">
      <div class="ctrl-head"><span>3DHT 挡位</span><span id="vGear" class="ctrl-val">D2</span></div>
      <select id="sGear">
        <option value="P">P 驻车</option>
        <option value="R">R 倒挡</option>
        <option value="N">N 空挡</option>
        <option value="D1">D1 一挡</option>
        <option value="D2" selected>D2 二挡</option>
        <option value="D3">D3 三挡</option>
      </select>
    </div>

    <div class="ctrl">
      <div class="ctrl-head"><span>发动机转速</span><span id="vRpm" class="ctrl-val">2450 RPM</span></div>
      <input id="rRpm" type="range" min="0" max="6000" step="50" value="2450">
    </div>
    <div class="ctrl">
      <div class="ctrl-head"><span>车速</span><span id="vSpd" class="ctrl-val">86 km/h</span></div>
      <input id="rSpd" type="range" min="0" max="210" step="1" value="86">
    </div>
    <div class="ctrl">
      <div class="ctrl-head"><span>总驱动功率</span><span id="vPwr" class="ctrl-val">42 kW</span></div>
      <input id="rPwr" type="range" min="-50" max="200" step="1" value="42">
    </div>
    <div class="ctrl">
      <div class="ctrl-head"><span>油门开度</span><span id="vAcc" class="ctrl-val">48%</span></div>
      <input id="rAcc" type="range" min="0" max="100" step="1" value="48">
    </div>
    <div class="ctrl">
      <div class="ctrl-head"><span>刹车开度</span><span id="vBrk" class="ctrl-val">0%</span></div>
      <input id="rBrk" type="range" min="0" max="100" step="1" value="0">
    </div>
    <div class="ctrl">
      <div class="ctrl-head"><span>电池 SOC</span><span id="vSoc" class="ctrl-val">56.0%</span></div>
      <input id="rSoc" type="range" min="0" max="100" step="1" value="56">
    </div>
    <div class="ctrl">
      <div class="ctrl-head"><span>油箱油量</span><span id="vFuel" class="ctrl-val">46%</span></div>
      <input id="rFuel" type="range" min="0" max="100" step="1" value="46">
    </div>

    <div>
      <h3>驾驶模式 (第二屏右翼)</h3>
      <div class="modes4">
        <button class="pbtn on" data-dm="smart" onclick="setDriveMode('smart',this)">智能</button>
        <button class="pbtn" data-dm="ev" onclick="setDriveMode('ev',this)">纯电</button>
        <button class="pbtn" data-dm="range" onclick="setDriveMode('range',this)">增程</button>
        <button class="pbtn" data-dm="sport" onclick="setDriveMode('sport',this)">性能</button>
      </div>
    </div>

    <div>
      <h3>第二屏左翼模块插槽</h3>
      <div class="slots3">
        <button class="pbtn on" data-slot="tpms_flow" onclick="setLeftSlot('tpms_flow',this)">胎压能量</button>
        <button class="pbtn" data-slot="media" onclick="setLeftSlot('media',this)">音乐预留</button>
        <button class="pbtn" data-slot="nav_pip" onclick="setLeftSlot('nav_pip',this)">导航预留</button>
      </div>
    </div>

    <div>
      <h3>指示灯测试 (第二屏)</h3>
      <div class="lamps5">
        <button class="lbtn" onclick="toggleLamp('turnLeft',this)">左转</button>
        <button class="lbtn" onclick="toggleLamp('brakeOn',this)">踩刹车</button>
        <button class="lbtn" onclick="toggleLamp('turnRight',this)">右转</button>
        <button class="lbtn on" onclick="toggleLamp('posLight',this)">示宽</button>
        <button class="lbtn on" onclick="toggleLamp('lowBeam',this)">近光</button>
        <button class="lbtn blue" onclick="toggleLamp('highBeam',this)">远光</button>
        <button class="lbtn amber" onclick="toggleLamp('rearFog',this)">后雾</button>
        <button class="lbtn red" onclick="toggleLamp('epbOn',this)">EPB</button>
        <button class="lbtn" onclick="toggleLamp('autoHoldOn',this)">HOLD</button>
        <button class="lbtn red" onclick="toggleLamp('doorOpen',this)">车门</button>
        <button class="lbtn amber" onclick="toggleLamp('tpmsWarn',this)">胎压</button>
      </div>
    </div>

    <div>
      <h3>智驾 ACC / ICC / SR 模拟 (主题 2)</h3>
      <div class="modes4" style="margin-bottom:6px">
        <button class="mbtn on" data-adas="off" onclick="setAdasMode('off',this)">关闭</button>
        <button class="mbtn" data-adas="acc" onclick="setAdasMode('acc',this)">ACC</button>
        <button class="mbtn" data-adas="icc" onclick="setAdasMode('icc',this)">ICC领航</button>
        <button class="mbtn" data-adas="override" onclick="setAdasMode('override',this)">超控</button>
      </div>
      <div class="ctrl">
        <label><span>弯道曲率</span><b id="vCrvt">0</b></label>
        <input id="rCrvt" type="range" min="-25" max="25" value="0" oninput="pushData()">
      </div>
      <div class="lamps5">
        <button class="lbtn" onclick="toggleLamp('srTraffic',this)">前车+邻车</button>
        <button class="lbtn" onclick="toggleLamp('bsdLeft',this)">左盲区</button>
        <button class="lbtn" onclick="toggleLamp('bsdRight',this)">右盲区</button>
        <button class="lbtn red" onclick="toggleLamp('emgLeft',this)">左压线</button>
        <button class="lbtn" onclick="cycleGap(this)">时距:2格</button>
      </div>
    </div>

    <div class="tip">
      已按车机真实物理逻辑像素等比缩放（主屏 1440×1784、真仪表 1920×532），画面 100% 还原实车单屏比例。
    </div>
  </aside>

<script>
const MODES = {
  main:    { w: 1440, h: 1784, src: '/ui-main.html', overlay: false },
  overlay: { w: 1440, h: 1920, src: '/ui-overlay.html', overlay: true },
  cluster: { w: 1920, h: 532, src: '/ui-cluster.html', overlay: false },
  cluster_rear: { w: 1920, h: 532, src: '/ui-cluster-l6rear.html', overlay: false }
};

let currentMode = new URLSearchParams(location.search).get('mode') || 'main';
if (!MODES[currentMode]) currentMode = 'main';
let driveMode = 'smart';
let leftSlot = 'tpms_flow';
const lamps = { turnLeft: false, turnRight: false, brakeOn: false, posLight: true, lowBeam: true, highBeam: false, rearFog: false, epbOn: false, autoHoldOn: false, doorOpen: false, tpmsWarn: false, srTraffic: false, bsdLeft: false, bsdRight: false, emgLeft: false };
let adasMode = 'off';
let adasGap = 2;
function setAdasMode(m, btn) {
  adasMode = m;
  document.querySelectorAll('[data-adas]').forEach(b => b.classList.toggle('on', b === btn));
  if (m === 'acc' || m === 'icc') {
    lamps.srTraffic = true;
    sGear.value = 'D2'; rSpd.value = 88; rRpm.value = 1850; rPwr.value = 24;
  }
  pushData();
}
function cycleGap(btn) {
  adasGap = (adasGap % 3) + 1;
  btn.textContent = '时距:' + adasGap + '格';
  pushData();
}
let baseMock = null;
const host = document.getElementById('vpHost');
const outer = document.getElementById('devOuter');
const inner = document.getElementById('devInner');
const frame = document.getElementById('previewFrame');
const scaleTag = document.getElementById('scaleTag');

function layoutDevice() {
  const m = MODES[currentMode];
  const padW = host.clientWidth - 16;
  const padH = host.clientHeight - 16;
  const k = Math.min(padW / m.w, padH / m.h, 1.0);
  outer.style.width = Math.round(m.w * k) + 'px';
  outer.style.height = Math.round(m.h * k) + 'px';
  inner.style.width = m.w + 'px';
  inner.style.height = m.h + 'px';
  inner.style.transform = 'scale(' + k + ')';
  inner.className = 'device-inner' + (m.overlay ? ' overlay-bg' : '');

  if (m.overlay) {
    frame.style.position = 'absolute';
    frame.style.top = '96px';
    frame.style.left = '430px';
    frame.style.width = '580px';
    frame.style.height = '84px';
  } else {
    frame.style.position = 'static';
    frame.style.width = m.w + 'px';
    frame.style.height = m.h + 'px';
  }
  scaleTag.textContent = m.w + '×' + m.h + ' · ' + Math.round(k * 100) + '%';
}

window.addEventListener('resize', layoutDevice);

document.querySelectorAll('.vbtn').forEach(b => {
  b.onclick = () => {
    document.querySelectorAll('.vbtn').forEach(x => x.classList.remove('on'));
    b.classList.add('on');
    currentMode = b.dataset.mode;
    frame.src = MODES[currentMode].src;
    layoutDevice();
  };
});

fetch('/mock.json').then(r => r.json()).then(d => { baseMock = d; pushData(); });

frame.onload = () => {
  try { frame.contentWindow.__PREVIEW_PUSH__ = true; } catch(e) {}
  pushData();
};

const PRESETS = {
  idle:     { flow: 7,  gear: 'P',  rpm: 0,    spd: 0,   pwr: 0,   acc: 0,  brk: 0 },
  rev:      { flow: 6,  gear: 'R',  rpm: 0,    spd: 12,  pwr: 8,   acc: 15, brk: 0 },
  ev:       { flow: 6,  gear: 'D1', rpm: 0,    spd: 46,  pwr: 18,  acc: 22, brk: 0 },
  eng_d2:   { flow: 4,  gear: 'D2', rpm: 2150, spd: 82,  pwr: 36,  acc: 35, brk: 0 },
  eng_chg:  { flow: 5,  gear: 'D2', rpm: 2450, spd: 76,  pwr: 42,  acc: 30, brk: 0 },
  boost_d3: { flow: 2,  gear: 'D3', rpm: 4350, spd: 128, pwr: 168, acc: 88, brk: 0 },
  series:   { flow: 14, gear: 'D1', rpm: 1850, spd: 32,  pwr: 26,  acc: 28, brk: 0 },
  regen:    { flow: 10, gear: 'D2', rpm: 0,    spd: 54,  pwr: -28, acc: 0,  brk: 35 },
  park_gen: { flow: 9,  gear: 'P',  rpm: 1500, spd: 0,   pwr: -12, acc: 0,  brk: 0 },
  charge:   { flow: 1,  gear: 'P',  rpm: 0,    spd: 0,   pwr: -7,  acc: 0,  brk: 0 }
};

window.applyPreset = function(name) {
  const p = PRESETS[name]; if (!p) return;
  sFlow.value = p.flow; sGear.value = p.gear; rRpm.value = p.rpm;
  rSpd.value = p.spd; rPwr.value = p.pwr; rAcc.value = p.acc; rBrk.value = p.brk;
  pushData();
};

window.setDriveMode = function(m, btn) {
  driveMode = m;
  document.querySelectorAll('[data-dm]').forEach(x => x.classList.remove('on'));
  if (btn) btn.classList.add('on');
  pushData();
};
window.setLeftSlot = function(s, btn) {
  leftSlot = s;
  latestCfg = Object.assign({}, latestCfg, { leftSlot: s });
  document.querySelectorAll('[data-slot]').forEach(x => x.classList.remove('on'));
  if (btn) btn.classList.add('on');
  fetch('/api/config', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(latestCfg) }).catch(() => {});
  pushData();
};
window.toggleLamp = function(k, btn) {
  lamps[k] = !lamps[k];
  if (btn) btn.classList.toggle('on', lamps[k]);
  pushData();
};

['sFlow','sGear','rRpm','rSpd','rPwr','rAcc','rBrk','rSoc','rFuel'].forEach(id => {
  document.getElementById(id).oninput = pushData;
});

let latestCfg = {};
function syncServerCfg() {
  fetch('/api/config').then(r => r.ok ? r.json() : null).then(c => {
    if (!c) return;
    latestCfg = c;
    if (c.leftSlot && c.leftSlot !== leftSlot) {
      leftSlot = c.leftSlot;
      document.querySelectorAll('[data-slot]').forEach(x => x.classList.toggle('on', x.dataset.slot === leftSlot));
    }
  }).catch(() => {});
  if (currentMode === 'cluster') {
    fetch('/api/themes').then(r => r.ok ? r.json() : null).then(list => {
      if (!list) return;
      const act = list.find(t => t.active);
      if (act && act.previewPath) {
        const want = '/' + act.previewPath.replace(/^\/+/, '');
        if (!frame.dataset.curSrc || frame.dataset.curSrc !== want) {
          frame.dataset.curSrc = want;
          frame.src = want;
        }
      }
    }).catch(() => {});
  }
}
setInterval(syncServerCfg, 1000);
syncServerCfg();

function pushData() {
  const flow = Number(sFlow.value), gear = sGear.value, rpm = Number(rRpm.value);
  const spd = Number(rSpd.value), pwr = Number(rPwr.value), acc = Number(rAcc.value);
  const brk = Number(rBrk.value), soc = Number(rSoc.value), fuel = Number(rFuel.value);

  vFlow.textContent = flow; vGear.textContent = gear; vRpm.textContent = rpm + ' RPM';
  vSpd.textContent = spd + ' km/h'; vPwr.textContent = pwr + ' kW';
  vAcc.textContent = acc + '%'; vBrk.textContent = brk + '%'; vSoc.textContent = soc.toFixed(1) + '%';
  vFuel.textContent = fuel + '%';

  const evRangeKm = Math.round(soc * 0.95);
  const fuelRangeKm = Math.round(fuel * 11.4);
  const payload = {
    leftSlot: leftSlot,
    clusterCfg: {
      nightAutoDim: latestCfg.nightAutoDim !== false,
      blindSpotEnabled: !!latestCfg.blindSpotEnabled,
      bsLeftTurn: latestCfg.bsLeftTurn !== false,
      bsRightTurn: latestCfg.bsRightTurn !== false,
      bsHazard: !!latestCfg.bsHazard,
      bsReverse: !!latestCfg.bsReverse,
      bsDelaySec: latestCfg.bsDelaySec != null ? Number(latestCfg.bsDelaySec) : 2
    },
    status: {
      connected: true,
      mode: '离线预览 (实车快照)',
      httpUrl: 'http://127.0.0.1:8765',
      summary: '模式: 离线预览 (mock.json)\n实车可读 VHAL 属性: 1230 项\n主屏: 1440×1784 | 第二屏: 2880×1080',
      overlayEnabled: false,
      clusterEnabled: false
    },
    core: Object.assign({}, baseMock ? baseMock.core : {}, {
      powerFlowMode: flow,
      gearDisplay: gear,
      gearLever: gear.startsWith('D') ? 'D' : gear,
      gearActual: gear.startsWith('D') ? gear.slice(1) : '--',
      gearPtAct: gear.startsWith('D') ? Number(gear.slice(1)) : 0,
      engineRpm: rpm,
      speedKmh: spd,
      totalDrivePower: pwr,
      powerPercent: Math.min(100, Math.round(Math.abs(pwr) / 2)),
      accelPedal: acc,
      brakePedal: lamps.brakeOn ? Math.max(brk, 38) : brk,
      soc: soc,
      hvVoltage: 366.5 + (soc - 38) * 0.4,
      hvCurrent: Number((pwr * 1000 / 366.5).toFixed(1)),
      fuelPct: fuel,
      evRangeKm: evRangeKm,
      fuelRangeKm: fuelRangeKm,
      totalRangeKm: evRangeKm + fuelRangeKm,
      driveMode: driveMode,
      avgElecCons: 14.4,
      avgFuelCons: 0.3,
      ready: flow !== 0,
      turnLeft: lamps.turnLeft,
      turnRight: lamps.turnRight,
      posLight: lamps.posLight,
      lowBeam: lamps.lowBeam,
      highBeam: lamps.highBeam,
      rearFog: lamps.rearFog,
      epbOn: lamps.epbOn || gear === 'P',
      autoHoldOn: lamps.autoHoldOn,
      doorOpen: lamps.doorOpen,
      tpmsWarn: lamps.tpmsWarn,
      fuelLow: fuel < 12,
      consRangeLabel: '近50km'
    }),
    media: {
      title: '晴天',
      artist: '周杰伦',
      album: '叶惠美',
      source: 'QQ 音乐',
      lyric: '刮风这天 我试过握着你手 · 但偏偏 雨渐渐 大到我看你不见',
      art: '',
      playing: true,
      posMs: ((Date.now() / 1000) % 269) * 1000,
      durMs: 269000
    },
    adas: (function() {
      const crvtEl = document.getElementById('rCrvt');
      const crvt = crvtEl ? Number(crvtEl.value) : 0;
      const vCrvt = document.getElementById('vCrvt');
      if (vCrvt) vCrvt.textContent = crvt === 0 ? '直道' : (crvt > 0 ? ('右弯 ' + crvt) : ('左弯 ' + Math.abs(crvt)));
      const objs = [];
      if (lamps.srTraffic || adasMode === 'acc' || adasMode === 'icc') {
        objs.push({ id: 1, t: 1, x: 0.0, y: adasGap === 1 ? 18 : adasGap === 2 ? 28 : 40, h: 0, c: (adasMode !== 'off' ? 1 : 0) });
        objs.push({ id: 2, t: 2, x: -3.7, y: 36, h: 0, c: 0 });
        objs.push({ id: 3, t: 1, x: 3.6, y: 20, h: 0, c: lamps.bsdLeft ? 2 : 0 });
      }
      return {
        state: adasMode,
        setSpeed: adasMode === 'off' ? 0 : 100,
        timeGap: adasMode === 'off' ? 0 : adasGap,
        tsrSpeed: adasMode === 'off' ? 0 : 100,
        roadCrvt: crvt,
        laneLeM: 1.85, laneRiM: -1.85,
        laneLeTyp: 1, laneRiTyp: 1,
        laneLeCol: lamps.emgLeft ? 4 : (adasMode === 'icc' ? 2 : 1),
        laneRiCol: adasMode === 'icc' ? 2 : 1,
        emgLane: lamps.emgLeft ? 1 : 0,
        bsdLeft: lamps.bsdLeft ? 1 : 0,
        bsdRight: lamps.bsdRight ? 1 : 0,
        objs: objs
      };
    })(),
    raw: Object.assign({}, baseMock ? baseMock.raw : {}, {
      '0x21401DA3': rpm, '0x21401DA4': flow,
      '0x21401A01': gear === 'P' ? 0 : gear === 'R' ? 1 : gear === 'N' ? 2 : 3,
      '0x21401A02': gear.startsWith('D') ? Number(gear.slice(1)) : 0,
      '0x21401A79': Math.round(soc * 10)
    })
  };
  try { if (frame.contentWindow && typeof frame.contentWindow.onData === 'function') frame.contentWindow.onData(payload); } catch(e) {}
}

document.querySelectorAll('.vbtn').forEach(x => x.classList.toggle('on', x.dataset.mode === currentMode));
frame.src = MODES[currentMode].src;
layoutDevice();
setInterval(pushData, 500);
</script>
</body>
</html>
"""

class Handler(http.server.BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        pass

    def _send_bytes(self, code, ctype, data):
        self.send_response(code)
        self.send_header('Content-Type', ctype)
        self.send_header('Cache-Control', 'no-store')
        self.send_header('Access-Control-Allow-Origin', '*')
        self.send_header('Access-Control-Allow-Methods', 'GET, POST, OPTIONS')
        self.send_header('Access-Control-Allow-Headers', 'Content-Type')
        self.send_header('Content-Length', str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def _send_json(self, obj, code=200):
        self._send_bytes(code, 'application/json; charset=utf-8', json.dumps(obj, ensure_ascii=False).encode('utf-8'))

    def do_OPTIONS(self):
        self._send_bytes(204, 'text/plain', b'')

    def do_POST(self):
        parsed = urlparse(self.path)
        path = parsed.path
        qs = parse_qs(parsed.query)
        clen = int(self.headers.get('Content-Length') or 0)
        body = self.rfile.read(clen) if clen > 0 else b''

        if path == '/api/themes/import':
            name = (qs.get('name') or ['custom_theme.html'])[0]
            try:
                tid = import_theme(name, body)
                self._send_json({'ok': True, 'id': tid, 'themes': list_themes()})
            except Exception as e:
                self._send_bytes(400, 'text/plain; charset=utf-8', str(e).encode('utf-8'))
            return
        if path == '/api/themes/apply':
            tid = (qs.get('id') or ['builtin_geely_3dial'])[0]
            cfg = load_cfg()
            cfg['activeThemeId'] = tid
            save_cfg(cfg)
            self._send_json({'ok': True, 'activeThemeId': tid, 'themes': list_themes()})
            return
        if path == '/api/themes/delete':
            tid = (qs.get('id') or [''])[0]
            ok = delete_theme(tid)
            self._send_json({'ok': ok, 'themes': list_themes()})
            return
        if path == '/api/config':
            try:
                incoming = json.loads(body.decode('utf-8')) if body else {}
                self._send_json(save_cfg(incoming))
            except Exception as e:
                self._send_bytes(400, 'text/plain; charset=utf-8', str(e).encode('utf-8'))
            return
        if path == '/api/selftest':
            self._send_json({'ok': True})
            return
        self.send_error(404)

    def do_GET(self):
        path = urlparse(self.path).path
        if path == '/' or path == '/index.html':
            self._send_bytes(200, 'text/html; charset=utf-8', PREVIEW_SHELL_HTML.encode('utf-8'))
            return
        if path == '/upload':
            self._send_bytes(200, 'text/html; charset=utf-8', UPLOAD_HTML.encode('utf-8'))
            return
        if path == '/api/themes':
            self._send_json(list_themes())
            return
        if path == '/api/config':
            self._send_json(load_cfg())
            return

        if path == '/mock.json':
            target = DEV / 'mock.json'
        elif path.startswith('/bg/'):
            target = DEV / 'bg' / path[4:]
        elif path.startswith('/themes/'):
            rel = path[len('/themes/'):]
            if '..' in rel:
                self.send_error(403)
                return
            target = THEMES_DIR / rel
        else:
            target = ASSETS / path.lstrip('/')

        if target.exists() and target.is_file():
            ctype, _ = mimetypes.guess_type(str(target))
            if target.suffix.lower() == '.webp':
                ctype = 'image/webp'
            ct = (ctype or 'application/octet-stream') + ('; charset=utf-8' if (ctype or '').startswith(('text/', 'application/json')) else '')
            self._send_bytes(200, ct, target.read_bytes())
        else:
            self.send_error(404)

if __name__ == '__main__':
    socketserver.TCPServer.allow_reuse_address = True
    with socketserver.TCPServer(('127.0.0.1', PORT), Handler) as httpd:
        print(f'G733 Preview v2 running at http://127.0.0.1:{PORT}', flush=True)
        httpd.serve_forever()
