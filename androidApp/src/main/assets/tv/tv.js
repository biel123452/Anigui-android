(function () {
  'use strict';
  var video = document.getElementById('video');
  var title = document.getElementById('title');
  var status = document.getElementById('state');
  var play = document.getElementById('play');
  var mp4 = document.getElementById('mp4');
  var alternate = document.getElementById('alternate');
  var file = document.getElementById('file');
  var download = document.getElementById('download');
  var progress = document.getElementById('progress');
  var playback = '';
  var selected = '';
  var selectedManifest = '';
  var manifest = 'live.m3u8';
  var mediaBase = '';
  var session = null;
  var published = 0;
  var pendingSeek = 0;
  var captions = false;
  var hls = null;
  var broken = false;

  var modeBeforeError = '';

  function nativeHls() {
    return !!video.canPlayType('application/vnd.apple.mpegurl');
  }

  function javascriptHls() {
    if (!window.Hls || !window.Hls.isSupported()) return false;
    var mediaSource = window.Hls.getMediaSource();
    return !!mediaSource && mediaSource.isTypeSupported('video/mp4; codecs="avc1.42E01E"');
  }

  function fail() {
    broken = true;
    modeBeforeError = selected;
    alternate.hidden = !(nativeHls() && javascriptHls() &&
      (selected === 'native-hls' || selected === 'js-hls'));
    status.textContent = alternate.hidden ?
      'O navegador não reproduziu este vídeo. Tente o MP4 quando estiver pronto.' :
      'O navegador não reproduziu a transmissão. Tente o outro player ao vivo.';
  }

  function clearPlayer() {
    var engine = hls;
    hls = null;
    selected = '';
    selectedManifest = '';
    pendingSeek = 0;
    broken = false;
    alternate.hidden = true;
    if (engine) engine.destroy();
    video.removeAttribute('src');
    video.load();
  }

  function isHls(mode) {
    return mode === 'native-hls' || mode === 'js-hls';
  }

  function setSource(mode, resumeAt) {
    if (mode === selected && (!isHls(mode) || selectedManifest === manifest) && !broken) return;
    clearPlayer();
    selected = mode;
    selectedManifest = manifest;
    if (mode === 'js-hls') {
      var engine = new window.Hls({ enableWorker: false, lowLatencyMode: false, startPosition: resumeAt, maxBufferLength: 30 });
      hls = engine;
      engine.on(window.Hls.Events.ERROR, function (_, error) {
        if (engine === hls && error.fatal) fail();
      });
      engine.attachMedia(video);
      if (captions) {
        engine.once(window.Hls.Events.SUBTITLE_TRACKS_UPDATED, function () {
          if (engine === hls && engine.subtitleTracks.length) {
            engine.subtitleTrack = 0;
            engine.subtitleDisplay = true;
          }
        });
      }
      engine.loadSource(selectedManifest);
    } else {
      pendingSeek = resumeAt;
      video.src = mode === 'native-hls' ? selectedManifest : mediaBase + (mode === 'mp4' ? 'video.mp4' : 'original');
    }
  }

  function watch(mode, resumeAt) {
    setSource(mode, resumeAt || 0);
    var attempt = video.play();
    if (attempt && attempt.catch) attempt.catch(function () {
      if (selected === mode && video.error) fail();
    });
  }

  function shortLiveSnapshot() {
    if (!isHls(selected) || selectedManifest === manifest || published <= 0) return false;
    var available = isFinite(video.duration) ? video.duration :
      (video.seekable.length ? video.seekable.end(video.seekable.length - 1) : 0);
    if (!available && video.ended) available = video.currentTime;
    return available > 0 && available + 2 < published;
  }

  function recoverIfShort() {
    if (shortLiveSnapshot() && (!video.paused || video.ended)) {
      watch(selected, Math.min(video.currentTime, Math.max(0, published - 1)));
    }
  }

  function render(state) {
    title.textContent = state.title || 'Estúdio de TV';
    var original = state.phase === 'Original';
    var nextSession = state.session || '';
    if (session !== null && session !== nextSession) clearPlayer();
    session = nextSession;
    mediaBase = /^[a-z0-9]{12}$/.test(session) ? 'media/' + session + '/' : '';
    published = (state.published || 0) / 1000;
    captions = !!state.subtitleInBrowser;
    manifest = mediaBase + (published ? (captions ? 'vod-master.m3u8' : 'vod.m3u8')
      : (captions ? 'master.m3u8' : 'live.m3u8'));
    file.href = mediaBase + 'original';
    download.href = mediaBase + 'video.mp4';
    if (state.phase === 'Incomplete' && selected) clearPlayer();
    mp4.textContent = state.subtitleInBrowser ? 'Usar MP4 sem legenda' : 'Usar MP4 pronto';
    download.textContent = state.subtitleInBrowser ? 'Baixar MP4 sem legenda' : 'Baixar MP4';
    // Some browsers advertise native HLS but reject event playlists during conversion.
    var live = javascriptHls() ? 'js-hls' : nativeHls() ? 'native-hls' : '';
    playback = original ? 'original' : state.ready && live ? live : state.mp4 ? 'mp4' : '';
    play.textContent = state.phase === 'Encoding' && playback ? 'Assistir enquanto converte' : 'Reproduzir';
    play.disabled = !playback;
    mp4.hidden = !state.mp4;
    file.hidden = !original;
    download.hidden = !state.mp4;
    progress.hidden = state.phase !== 'Encoding';
    if (state.duration > 0) progress.value = Math.min(100, 100 * state.position / state.duration);
    else progress.removeAttribute('value');
    recoverIfShort();
    if (broken) return;
    switch (state.phase) {
      case 'Original': status.textContent = 'Arquivo original disponível. O navegador precisa aceitar seus codecs.'; break;
      case 'Encoding':
        status.textContent = playback ? 'Reprodução disponível enquanto o celular converte.' :
          (state.ready ? 'Este navegador não aceita HLS. Aguarde a versão MP4, se ativada.' : (state.message || 'Preparando os primeiros segundos…'));
        break;
      case 'Finalizing': status.textContent = 'O celular está montando a versão MP4.'; break;
      case 'Ready':
        var seconds = Math.round(published);
        var duration = Math.floor(seconds / 60) + ':' + ('0' + (seconds % 60)).slice(-2);
        status.textContent = state.message || ('Conversão concluída' + (published ? ' · ' + duration : '.'));
        break;
      case 'Incomplete': status.textContent = state.message || 'A conversão terminou antes do fim do vídeo.'; break;
      default: status.textContent = 'Aguardando o celular…';
    }
  }

  function poll() {
    fetch('status', { cache: 'no-store' }).then(function (res) {
      if (!res.ok) throw new Error('status');
      return res.json();
    }).then(render).catch(function () {
      status.textContent = 'Sem conexão com o celular. Verifique o Wi-Fi e o Estúdio de TV.';
    }).then(function () { window.setTimeout(poll, 2000); });
  }

  if (video.textTracks && video.textTracks.addEventListener) {
    video.textTracks.addEventListener('addtrack', function (event) {
      if (selected === 'native-hls' && captions &&
          event.track && (event.track.kind === 'subtitles' || event.track.kind === 'captions')) {
        event.track.mode = 'showing';
      }
    });
  }
  video.addEventListener('error', function () {
    if (selected && video.error) fail();
  });
  video.addEventListener('loadedmetadata', function () {
    if (pendingSeek > 0) {
      var position = pendingSeek;
      pendingSeek = 0;
      try { video.currentTime = position; } catch (_) { /* Older TV engines may not allow seeking yet. */ }
    }
    recoverIfShort();
  });
  video.addEventListener('ended', recoverIfShort);
  play.addEventListener('click', function () {
    if (playback) watch(playback, isHls(selected) && selectedManifest !== manifest ? video.currentTime : 0);
  });
  alternate.addEventListener('click', function () {
    watch(modeBeforeError === 'native-hls' ? 'js-hls' : 'native-hls');
  });
  mp4.addEventListener('click', function () { watch('mp4'); });
  poll();
}());
