/*
 * Page-side half of the guest YouTube Music playback path.
 *
 * The page is never navigated by the app: it is a blank YouTube-origin page that
 * hosts two pieces of third-party JavaScript obtained from YouTube at runtime.
 *
 *  - BotGuard's interpreter, which produces the proof-of-origin token that the
 *    YTMUSIC audio servers require.
 *  - YouTube's player script, from which the `n` signature transform is
 *    extracted. The SABR URL only plays after its `n` parameter is transformed.
 *
 * Nothing is stored: the interpreter, player script, tokens and audio are all
 * transient. Only finished tokens and transformed URLs are handed back to the
 * app through the small bridge below.
 */
(function () {
  if (window.__ipodInstalled) return;
  window.__ipodInstalled = true;

  // Results are delivered asynchronously so evaluateJavascript never has to
  // wait on a promise. Only opaque strings cross the bridge.
  window.__ipodRun = function (id, fn) {
    Promise.resolve()
      .then(fn)
      .then(function (value) {
        IpodBridge.post(JSON.stringify({
          id: id,
          ok: true,
          value: value === undefined ? null : value
        }));
      })
      .catch(function (error) {
        IpodBridge.post(JSON.stringify({
          id: id,
          ok: false,
          error: String((error && (error.stack || error.message)) || error)
        }));
      });
  };

  window.__ipodMintSetup = async function (globalName, program, interpreter) {
    // BotGuard's interpreter is a script, not a function: run it in an inner
    // function so that only its intended global survives.
    (0, eval)('(() => {' + interpreter + '\n})();');
    var vm = globalThis[globalName];
    if (!vm || typeof vm.a !== 'function') {
      throw new Error(
        'BotGuard is unavailable (vm=' + (typeof vm) +
        ' origin=' + String(location.origin) +
        ' href=' + String(location.href).slice(0, 40) +
        ' ua=' + String(navigator.userAgent).slice(0, 24) + ')'
      );
    }
    var started;
    var functions = new Promise(function (resolve) { started = resolve; });
    var quiet = function () {};
    await vm.a(
      program,
      function (snapshot) { started(snapshot); },
      true,
      undefined,
      quiet,
      [[], []],
      undefined,
      false,
      [quiet, quiet, quiet, quiet, quiet]
    );
    var snapshot = await functions;
    var signals = [];
    var answer = await new Promise(function (resolve) {
      snapshot(resolve, [undefined, undefined, signals, undefined]);
    });
    if (!signals.length || typeof signals[0] !== 'function') {
      throw new Error('BotGuard returned no minter');
    }
    window.__ipodSignals = signals;
    return answer;
  };

  window.__ipodInstallMinter = async function (integrityToken) {
    var standard = integrityToken
      .split('-').join('+')
      .split('_').join('/')
      .split('.').join('=');
    while (standard.length % 4 !== 0) standard += '=';
    var mint = await window.__ipodSignals[0](
      Uint8Array.from(atob(standard), function (c) { return c.charCodeAt(0); })
    );
    if (typeof mint !== 'function') {
      throw new Error('BotGuard returned no minter');
    }
    window.__ipodMintFn = mint;
    return true;
  };

  window.__ipodMint = async function (binding) {
    if (typeof window.__ipodMintFn !== 'function') {
      throw new Error('BotGuard minter is not ready');
    }
    var bytes = await window.__ipodMintFn(new TextEncoder().encode(binding));
    return btoa(String.fromCharCode.apply(null, bytes))
      .split('+').join('-')
      .split('/').join('_');
  };

  // Loads YouTube's player script and exposes its `n` transform. The script is
  // fetched and evaluated inside the page so that the multi-megabyte source
  // never crosses the app bridge.
  window.__ipodLoadPlayer = async function () {
    if (typeof window.__ipodNsig === 'function') {
      return { sts: window.__ipodSts || 0 };
    }
    var api = await (await fetch('https://www.youtube.com/iframe_api', { credentials: 'include' })).text();
    // The widget API document escapes every slash, so `\/s\/player\/<id>\/`.
    var idMatch = api.replace(/\\\//g, '/').match(/player\/([a-zA-Z0-9_-]+)\//);
    if (!idMatch) throw new Error('YouTube player id was not found');
    var base = 'https://www.youtube.com/s/player/' + idMatch[1] + '/';
    var candidates = [
      'player_es6.vflset/en_US/base.js',
      'player_ias.vflset/en_US/base.js'
    ];
    var js = '';
    for (var i = 0; i < candidates.length && !js; i++) {
      var response = await fetch(base + candidates[i], { credentials: 'include' });
      if (response.ok) js = await response.text();
    }
    if (!js) throw new Error('YouTube player script did not download');

    var nsigMatch = js.match(
      /([A-Za-z0-9_$]+)=function\(([A-Za-z0-9_$]+),([A-Za-z0-9_$]+)="",([A-Za-z0-9_$]+)=""\)\{[\s\S]{0,5000}?set\("alr","yes"\)/
    );
    if (!nsigMatch) throw new Error('YouTube n-signature function was not found');
    var stsMatch = js.match(/signatureTimestamp:(\d+)/);
    if (!stsMatch) throw new Error('YouTube signature timestamp was not found');

    var tail = /\}\)\(_yt_player\);\s*$/;
    if (!tail.test(js)) throw new Error('YouTube player script shape was not recognized');
    var patched = js.replace(
      tail,
      ';globalThis.__ipodNsig=' + nsigMatch[1] + ';})(_yt_player);'
    );
    (0, eval)(patched);
    if (typeof window.__ipodNsig !== 'function') {
      throw new Error('YouTube n-signature function did not load');
    }
    window.__ipodSts = Number(stsMatch[1]);
    return { sts: window.__ipodSts };
  };

  // Returns the SABR URL with its `n` parameter transformed. The player script
  // sets it on the URL object it returns; a fresh URL keeps the rest untouched.
  window.__ipodDecipher = async function (url) {
    if (typeof window.__ipodNsig !== 'function') {
      throw new Error('YouTube n-signature function is not ready');
    }
    var target = new URL(url);
    var result = window.__ipodNsig(target.href);
    var n = null;
    if (result && typeof result.get === 'function') {
      n = result.get('n');
    } else if (result && result.searchParams) {
      n = result.searchParams.get('n');
    }
    if (!n) throw new Error('YouTube returned no transformed n parameter');
    target.searchParams.set('n', n);
    return target.toString();
  };

  // A desktop-shaped environment is what BotGuard expects from YouTube's web
  // player. These overrides are best-effort; a failure is harmless.
  try {
    Object.defineProperty(navigator, 'platform', { get: function () { return 'Win32'; } });
  } catch (e) {}
  try {
    Object.defineProperty(navigator, 'webdriver', { get: function () { return false; } });
  } catch (e) {}
  window.chrome = window.chrome || { runtime: {} };
  window.__ipodPageReady = true;
})();
