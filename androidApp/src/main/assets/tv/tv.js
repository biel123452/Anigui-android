(function () {
  'use strict';
  var samsung = window.location.pathname === '/samsung';
  var samsungLauncher = samsung && window.location.hash === '#app';
  var samsungOpened = false;
  var samsungPlayer;
  var samsungHint;
  var samsungFailure;
  var samsungTimer;
  var video = document.getElementById('video');
  if (samsung) {
    document.documentElement.classList.add('samsung-tv');
    video.controls = false;
    samsungPlayer = video.parentElement;
    samsungPlayer.tabIndex = -1;
    samsungPlayer.setAttribute('aria-label', 'Player em tela cheia');
    samsungHint = document.createElement('p');
    samsungHint.className = 'samsung-hint';
    samsungHint.setAttribute('role', 'status');
    samsungHint.hidden = true;
    samsungPlayer.appendChild(samsungHint);
    samsungFailure = document.createElement('div');
    samsungFailure.className = 'samsung-error';
    samsungFailure.hidden = true;
    samsungPlayer.appendChild(samsungFailure);
    if (samsungLauncher) {
      var connectionSettings = document.createElement('button');
      connectionSettings.type = 'button';
      connectionSettings.className = 'samsung-back';
      connectionSettings.textContent = 'Trocar IP';
      connectionSettings.addEventListener('click', function () { window.history.back(); });
      document.querySelector('.masthead').appendChild(connectionSettings);
    }
  }
  var title = document.getElementById('title');
  var status = document.getElementById('state');
  var play = document.getElementById('play');
  var nextButton = document.getElementById('next');
  var prepare = document.getElementById('prepare');
  var prepareStatus = document.getElementById('prepare-status');
  var prepareProgress = document.getElementById('prepare-progress');
  var queue = document.getElementById('queue');
  var connection = document.getElementById('connection');
  var standby = document.getElementById('standby');
  var sourceMeta = document.getElementById('source-meta');
  var captionMeta = document.getElementById('caption-meta');
  var prepareRequest = false;
  var prepareError = '';
  var waitingForNext = false;
  var nextOriginSession = '';
  var mp4 = document.getElementById('mp4');
  var alternate = document.getElementById('alternate');
  var file = document.getElementById('file');
  var download = document.getElementById('download');
  var progress = document.getElementById('progress');
  var conversionIo = document.getElementById('conversion-io');
  var playback = '';
  var selected = '';
  var selectedManifest = '';
  var manifest = 'live.m3u8';
  var mediaBase = '';
  var session = null;
  var published = 0;
  var rolling = false;
  var pendingSeek = 0;
  var captions = false;
  var hls = null;
  var broken = false;

  var modeBeforeError = '';
  var samsungRetried = false;

  function samsungFull() {
    return samsung && document.documentElement.classList.contains('samsung-full');
  }

  function samsungMessage(text) {
    window.clearTimeout(samsungTimer);
    samsungHint.textContent = text;
    samsungHint.hidden = false;
    samsungTimer = window.setTimeout(function () { samsungHint.hidden = true; }, 2000);
  }

  function samsungEnter() {
    if (!samsung || samsungFull()) return;
    samsungRetried = false;
    document.documentElement.classList.add('samsung-full');
    samsungPlayer.focus();
    samsungMessage('OK: pausar  ·  ← / →: 10 s  ·  Voltar: Estúdio');
  }

  function samsungExit() {
    document.documentElement.classList.remove('samsung-full');
    if (video.src || selected) video.pause();
    samsungHint.hidden = true;
    samsungFailure.hidden = true;
    if (!play.disabled) play.focus();
    else document.getElementById('library-toggle').focus();
  }

  function samsungSeek(delta) {
    if (!video.seekable.length) { samsungMessage('Avanço indisponível neste momento'); return; }
    var start = video.seekable.start(0);
    var end = video.seekable.end(video.seekable.length - 1);
    video.currentTime = Math.min(end, Math.max(start, video.currentTime + delta));
    samsungMessage(delta < 0 ? '−10 s' : '+10 s');
  }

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
    if (samsung && samsungFull()) {
      if (!alternate.hidden && selected === 'native-hls' && !samsungRetried) {
        samsungRetried = true;
        watch('js-hls', video.currentTime || 0);
        return;
      }
      samsungFailure.textContent = 'Não foi possível reproduzir. Pressione Voltar. No Estúdio, tente converter para H.264 com áudio AAC.';
      samsungFailure.hidden = false;
    }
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
    if (samsungFailure) samsungFailure.hidden = true;
    if (engine) engine.destroy();
    standby.hidden = false;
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
    standby.hidden = true;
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
    if (!document.getElementById("library-preview").hidden) return;
    samsungEnter();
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

  function setConnection(online) {
    connection.textContent = online ? 'Rede local' : 'Sem conexão';
    connection.className = online ? 'badge' : 'badge offline';
  }

  function renderQueue(state) {
    var next = state.nextTitle || '';
    var info = state.prefetch || {};
    var busy = prepareRequest || info.phase === 'Downloading';
    var ready = info.phase === 'Ready';
    queue.hidden = !next || waitingForNext;
    document.getElementById('queue-current').textContent = state.title || '';
    document.getElementById('queue-next').textContent = next;
    nextButton.hidden = queue.hidden;
    prepare.hidden = queue.hidden || ready;
    prepare.disabled = busy;
    prepare.textContent = info.phase === 'Failed' ? 'Tentar preparar novamente' : 'Preparar próximo episódio';
    prepareProgress.hidden = !busy;
    var percent = info.total > 0 ? Math.min(100, Math.floor(100 * info.bytes / info.total)) : null;
    if (percent === null) prepareProgress.removeAttribute('value');
    else prepareProgress.value = percent;
    var note = prepareError || (ready ? 'Baixado no celular. Avance para começar a conversão.' :
      info.phase === 'Failed' ? info.message :
      busy ? 'Baixando no celular' + (percent === null ?
        (info.bytes > 0 ? ' · ' + (info.bytes / 1000000).toFixed(1) + ' MB' : '…') : ' · ' + percent + '%') +
        ' · Se avançar agora, o episódio abre sem a cópia completa.' :
      'Baixe em segundo plano enquanto assiste.');
    if (prepareStatus.textContent !== note) prepareStatus.textContent = note;
  }

  function render(state) {
    updateSettings(state);
    title.textContent = state.title || 'Estúdio de TV';
    setConnection(true);
    document.getElementById('stage-title').textContent = state.title || 'Sua sessão aparece aqui';
    sourceMeta.hidden = !state.sourceHeight && !state.sourceBits;
    sourceMeta.textContent = [state.sourceHeight ? 'Fonte ' + state.sourceHeight + 'p' : '',
      state.sourceBits ? state.sourceBits + ' bits' : ''].filter(Boolean).join(' · ');
    captionMeta.hidden = !state.subtitleInBrowser;
    var original = state.phase === 'Original';
    rolling = !!state.rolling;
    var nextSession = state.session || '';
    if (session !== null && session !== nextSession) {
      if (!waitingForNext && selected) { waitingForNext = true; nextOriginSession = session; }
      prepareError = '';
      clearPlayer();
    }
    session = nextSession;
    if (samsung && !samsungOpened && state.phase === 'Browsing' && /^[a-z0-9]{12}$/.test(session)) {
      samsungOpened = true;
      if (libraryPanel.hidden) document.getElementById('library-toggle').click();
      if (document.activeElement === document.body) document.getElementById('library-query').focus();
    }
    mediaBase = /^[a-z0-9]{12}$/.test(session) ? 'media/' + session + '/' : '';
    published = (state.published || 0) / 1000;
    captions = !!state.subtitleInBrowser;
    manifest = mediaBase + (published ? (captions ? 'vod-master.m3u8' : 'vod.m3u8')
      : (captions ? 'master.m3u8' : 'live.m3u8'));
    file.href = mediaBase + 'original';
    download.href = mediaBase + 'video.mp4';
    if (state.phase === 'Incomplete' && selected) {
      clearPlayer();
      if (samsungFull()) samsungExit();
    }
    mp4.textContent = state.subtitleInBrowser ? 'Usar MP4 sem legenda' : 'Usar MP4 pronto';
    download.textContent = state.subtitleInBrowser ? 'Baixar MP4 sem legenda' : 'Baixar MP4';
    // Some browsers advertise native HLS but reject event playlists during conversion.
    var live = samsung && nativeHls() ? 'native-hls' : javascriptHls() ? 'js-hls' : nativeHls() ? 'native-hls' : '';
    playback = original ? 'original' : state.ready && live ? live : state.mp4 ? 'mp4' : '';
    play.textContent = state.phase === 'Encoding' && playback ? 'Assistir enquanto converte' : 'Reproduzir';
    play.disabled = !playback;
    if (waitingForNext && nextSession && nextSession !== nextOriginSession && playback) {
      waitingForNext = false;
      watch(playback, 0);
    }
    renderQueue(state);
    mp4.hidden = !state.mp4;
    file.hidden = !original || samsung;
    download.hidden = !state.mp4 || samsung;
    var preparing = state.phase === 'Preparing';
    progress.hidden = !preparing && state.phase !== 'Encoding' && state.phase !== 'Finalizing';
    var total = preparing ? state.totalBytes : state.phase === 'Encoding' ? state.duration : 0;
    var done = preparing ? state.bytesRead : state.position;
    if (total > 0) progress.value = Math.min(100, 100 * (done || 0) / total);
    else progress.removeAttribute('value');
    var io = state.io;
    conversionIo.hidden = !io || !(preparing || state.phase === 'Encoding' || state.phase === 'Finalizing');
    if (!conversionIo.hidden) {
      var unit = function (bytes) {
        return (bytes / 1000000).toLocaleString('pt-BR', {minimumFractionDigits: 1, maximumFractionDigits: 1});
      };
      var rate = function (bytes) { return typeof bytes === 'number' ? unit(bytes) + ' MB/s' : 'medindo…'; };
      var metrics = io.remote ?
        ['Da nuvem: ' + rate(io.receiveRate) + ' · ' + unit(io.received) + ' MB recebidos'] : ['Origem: arquivo local'];
      if (io.reused > 0) metrics.push('Cache: ' + unit(io.reused) + ' MB reaproveitados');
      if (typeof io.readRate === 'number') metrics.push('Leitura local: ' + rate(io.readRate));
      metrics.push('Gravação no celular: ' + rate(io.writeRate));
      if (state.phase === 'Encoding') metrics.push(state.conversionPlan || 'Vídeo: H.264 via MediaCodec');
      conversionIo.textContent = '';
      metrics.forEach(function (metric) {
        var label = document.createElement('span');
        label.textContent = metric;
        conversionIo.appendChild(label);
      });
    }
    recoverIfShort();
    if (broken) return;
    switch (state.phase) {
      case 'Browsing': status.textContent = 'Site ativo. Escolha um vídeo na busca.'; break;
      case 'Configure': status.textContent = state.message || (state.webConfigure ? 'Escolha as opções abaixo ou no celular.' : 'Escolha as opções no celular.'); break;
      case 'Original': status.textContent = 'Arquivo original disponível. O navegador precisa aceitar seus codecs.'; break;
      case 'Preparing':
        status.textContent = (state.message || 'Preparando a transmissão…') +
          (state.bytesRead > 0 ? ' ' + (state.bytesRead / 1000000).toFixed(1) + ' MB lidos da origem.' : '');
        break;
      case 'Encoding':
        status.textContent = playback ? 'Reprodução disponível enquanto o celular converte.' :
          (state.ready ? (state.temporary ? 'Este navegador não aceita HLS.' : 'Este navegador não aceita HLS. Aguarde a versão MP4, se ativada.') :
            (state.message || 'Preparando os primeiros segundos…'));
        if (state.duration > 0) status.textContent += ' ' + Math.min(100, Math.floor(100 * (state.position || 0) / state.duration)) + '% convertido.';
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

  var libraryPanel = document.getElementById('library-content');
  var libraryStatus = document.getElementById('library-status');
  var libraryItems = document.getElementById('library-items');
  var libraryBack = document.getElementById('library-back');
  var libraryMore = document.getElementById('library-more');
  var libraryEntries = [];
  var source = 'acervo';
  var libraryHistory = [];
  var libraryRequest = 0;
  var pendingLibraryItem = null;
  var shownEntries = 0;
  var parentId = '';
  var settings = document.getElementById('tv-settings');
  var settingsForm = document.getElementById('tv-settings-form');
  var settingsSession = '';
  var settingsError = document.getElementById('settings-error');
  function sendControl(action, data) {
    if (!/^[a-z0-9]{12}$/.test(session || '')) return Promise.reject(new Error('Aguarde a sessão ficar pronta.'));
    return fetch('control/' + session + '/' + action, {
      method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(data), cache: 'no-store'
    }).then(function (response) {
      if (response.ok) return response.status === 200 && (action === 'browse' || action === 'search' || action === 'details') ? response.json() : {};
      return response.json().catch(function () { return {}; }).then(function (error) {
        throw new Error(error.message || 'Não foi possível concluir. Tente novamente.');
      });
    });
  }
  var detailsPanel = document.getElementById('library-details');
  var previewPanel = document.getElementById('library-preview');
  var previewMedia = document.getElementById('library-preview-media');
  var previewNote = document.getElementById('library-preview-note');
  var previewAudio = document.getElementById('library-preview-audio');
  var previewReturn = null;
  var titleReturn = null;
  var titleItem = null;
  function closePreview(restoreFocus) {
    previewAudio.hidden = true;
    previewAudio.onclick = null;
    var clip = previewMedia.querySelector('video, audio');
    if (clip) { clip.pause(); clip.removeAttribute('src'); clip.load(); }
    previewMedia.textContent = '';
    previewPanel.hidden = true;
    if (restoreFocus && previewReturn) previewReturn.focus();
    previewReturn = null;
  }
  function showArtwork(data) {
    var art = document.getElementById('library-art');
    var visible = 0;
    ['backdrop', 'poster'].forEach(function (key) {
      var img = document.getElementById('library-' + key);
      var value = key === 'backdrop' ? data.background : data.poster;
      var valid = typeof value === 'string' &&
        /^https:\/\/images\.metahub\.space\/(background|poster)\/(small|medium|large)\/tt[0-9]{7,12}\/img$/.test(value);
      img.hidden = !valid;
      if (valid) { img.src = value; visible++; } else img.removeAttribute('src');
    });
    art.classList.toggle("with-art", visible > 0);
    document.getElementById('library-art-open').hidden = document.getElementById('library-backdrop').hidden;
  }
  function closeDetails(restoreFocus) {
    closePreview(false);
    detailsPanel.hidden = true;
    showArtwork({});
    libraryItems.hidden = false;
    libraryMore.hidden = shownEntries >= libraryEntries.length;
    if (restoreFocus && titleReturn) titleReturn.focus();
    titleItem = null; titleReturn = null;
  }
  function showPreview(label, value, trailer, button, audioUrl) {
    closePreview(false);
    video.pause();
    previewReturn = button;
    document.getElementById('library-preview-title').textContent = label;
    previewNote.textContent = trailer ? 'O YouTube precisa permitir a reprodução incorporada.' : '';
    previewPanel.hidden = false;
    if (trailer) {
      var frame = document.createElement('iframe');
      frame.title = label;
      frame.setAttribute('referrerpolicy', 'strict-origin-when-cross-origin');
      frame.setAttribute('sandbox', 'allow-scripts allow-same-origin allow-presentation');
      frame.allow = 'autoplay; encrypted-media; fullscreen';
      frame.setAttribute('allowfullscreen', '');
      frame.src = 'https://www.youtube-nocookie.com/embed/' + value + '?autoplay=1&playsinline=1&hl=pt-BR';
      previewMedia.appendChild(frame);
    } else {
      var active = null;
      function playClip(audio, reason, originAudio) {
        var from = active ? active.currentTime : 0;
        if (active) {
          active.pause(); active.removeAttribute('src'); active.load();
          previewMedia.removeChild(active);
        }
        var clip = document.createElement(audio ? 'audio' : 'video');
        active = clip;
        clip.controls = true;
        clip.setAttribute('playsinline', '');
        previewAudio.hidden = false;
        previewAudio.textContent = audio ? 'Tentar vídeo' : 'Ouvir só o áudio';
        previewAudio.onclick = function () { playClip(!audio, audio ? '' : 'Somente áudio', !!audioUrl); };
        previewNote.textContent = reason;
        clip.src = audio && originAudio ? audioUrl : value;
        clip.addEventListener('loadedmetadata', function () {
          if (previewMedia.contains(clip) && isFinite(from) && from > 0 && from < clip.duration) clip.currentTime = from;
        });
        function fallback() { playClip(true, 'Vídeo indisponível · reproduzindo só o áudio', !!audioUrl); }
        clip.addEventListener('error', function () {
          if (!previewMedia.contains(clip)) return;
          if (!audio) fallback();
          else if (originAudio) playClip(true, 'Somente áudio · faixa do arquivo original', false);
          else previewNote.textContent = 'Não foi possível reproduzir esta faixa do AnimeThemes.';
        });
        if (!audio) clip.addEventListener('timeupdate', function () {
          if (previewMedia.contains(clip) && clip.currentTime >= from + 4 && !clip.videoWidth) fallback();
        });
        previewMedia.appendChild(clip);
        var attempt = clip.play();
        if (attempt && attempt.catch) attempt.catch(function (error) {
          if (previewMedia.contains(clip) && error.name === 'NotAllowedError') previewNote.textContent = 'Pressione Reproduzir para iniciar.';
        });
      }
      playClip(false, '', false);
    }
    document.getElementById('library-preview-close').focus();
  }
  function showTitle(item, button) {
    var sequence = ++libraryRequest;
    libraryStatus.textContent = 'Carregando ficha…';
    sendControl('details', {id: item.id, source: source}).catch(function (error) {
      return {description: error.message || 'Ficha indisponível.'};
    }).then(function (data) {
      if (sequence !== libraryRequest || libraryPanel.hidden) return;
      titleItem = item; titleReturn = button;
      detailsPanel.hidden = false;
      showArtwork(data);
      libraryItems.hidden = true; libraryMore.hidden = true;
      libraryStatus.textContent = '';
      document.getElementById('library-title').textContent = data.name || item.name;
      document.getElementById('library-synopsis').textContent = (data.description || '').replace(/<[^>]*>/g, '') || 'Sinopse indisponível.';
      var clips = document.getElementById('library-clips');
      clips.textContent = '';
      function add(label, value, trailer, audioUrl) {
        var action = document.createElement('button');
        action.type = 'button'; action.textContent = '▶ ' + label;
        action.addEventListener('click', function () { showPreview(label, value, trailer, action, audioUrl); });
        clips.appendChild(action);
      }
      (Array.isArray(data.trailers) ? data.trailers : []).slice(0, 10).forEach(function (id, index) {
        if (typeof id === 'string' && /^[A-Za-z0-9_-]{11}$/.test(id)) add('Trailer ' + (index + 1), id, true);
      });
      (Array.isArray(data.themes) ? data.themes : []).slice(0, 12).forEach(function (clip) {
        if (clip && typeof clip.url === 'string' && /^https:\/\/v\.animethemes\.moe\/[A-Za-z0-9][A-Za-z0-9._-]{0,220}\.webm$/.test(clip.url)) {
          var audioUrl = typeof clip.audioUrl === 'string' &&
            /^https:\/\/a\.animethemes\.moe\/[A-Za-z0-9][A-Za-z0-9._-]{0,220}\.ogg$/.test(clip.audioUrl) ? clip.audioUrl : null;
          add(String(clip.label || 'AnimeThemes').slice(0, 60), clip.url, false, audioUrl);
        }
      });
      var open = document.getElementById('library-title-open');
      open.textContent = item.kind === 'movie' || item.detail === 'Filme' ? 'Ver versões' : 'Abrir pasta';
      (clips.firstElementChild || open).focus();
    }).catch(function (error) { if (sequence === libraryRequest) libraryStatus.textContent = error.message; });
  }
  var artScreen = document.getElementById('art-screen');
  var artImage = document.getElementById('art-screen-image');
  var artButton = document.getElementById('library-art-open');
  var fullArt = false;
  function closeArt() {
    if (artScreen.hidden) return;
    function finish() {
      artScreen.hidden = true;
      artImage.removeAttribute('src');
      if (!artButton.hidden) artButton.focus();
    }
    if (document.fullscreenElement === artScreen && document.exitFullscreen) document.exitFullscreen().then(finish, finish);
    else finish();
  }
  artButton.addEventListener('click', function () {
    closePreview(false);
    artImage.src = document.getElementById('library-backdrop').src;
    artImage.alt = document.getElementById('library-title').textContent;
    artScreen.hidden = false;
    artScreen.focus();
    if (artScreen.requestFullscreen) artScreen.requestFullscreen().catch(function () {});
  });
  artScreen.addEventListener('click', closeArt);
  artScreen.addEventListener('keydown', function (event) { event.preventDefault(); event.stopPropagation(); });
  artScreen.addEventListener('keyup', function (event) { event.preventDefault(); event.stopPropagation(); closeArt(); });
  document.addEventListener('fullscreenchange', function () {
    if (document.fullscreenElement === artScreen) fullArt = true;
    else if (fullArt) { fullArt = false; closeArt(); }
  });
  document.getElementById('library-title-open').addEventListener('click', function () {
    if (titleItem) loadLibrary('browse', {id: titleItem.id}, true);
  });
  document.getElementById('library-title-close').addEventListener('click', function () { closeDetails(true); });
  document.getElementById('library-preview-close').addEventListener('click', function () { closePreview(true); });
  document.addEventListener('keydown', function (event) {
    if (event.key !== 'Escape' && event.key !== 'Backspace' && event.keyCode !== 10009) return;
    if (!artScreen.hidden) { event.preventDefault(); closeArt(); }
    else if (!previewPanel.hidden) { event.preventDefault(); closePreview(true); }
  });
  function showEntries() {
    var end = Math.min(libraryEntries.length, shownEntries + 40);
    for (var i = shownEntries; i < end; i++) {
      (function (item) {
        var button = document.createElement('button');
        button.type = 'button';
        button.disabled = !item.folder && !item.playable;
        var name = document.createElement('span');
        name.textContent = (item.folder ? '▰  ' : '▶  ') + item.name;
        button.appendChild(name);
        var meta = document.createElement('small');
        meta.textContent = item.detail || (item.folder ? 'Abrir' : item.playable ? 'Configurar e reproduzir' : 'Arquivo não reproduzível');
        button.appendChild(meta);
        button.addEventListener('click', function () {
          if (item.folder) {
            if (item.kind === 'acervo-title' || (source === 'stremio' && (item.kind === 'movie' ||
              item.kind === 'series' || item.detail === 'Filme' || item.detail === 'Série'))) showTitle(item, button);
            else loadLibrary('browse', {id: item.id}, true);
            return;
          }
          pendingLibraryItem = item;
          document.getElementById('library-confirm-title').textContent = 'Abrir ' + item.name + '? A conversão atual será interrompida.';
          document.getElementById('library-confirm').hidden = false;
          document.getElementById('library-confirm-open').focus();
        });
        libraryItems.appendChild(button);
      }(libraryEntries[i]));
    }
    shownEntries = end;
    libraryMore.hidden = end >= libraryEntries.length;
  }
  function drawLibrary() {
    shownEntries = 0;
    libraryItems.textContent = '';
    libraryBack.hidden = libraryHistory.length === 0;
    libraryStatus.textContent = libraryEntries.length ? libraryEntries.length + ' itens' : 'Nenhum item encontrado.';
    showEntries();
  }
  function focusFirstResult() {
    var first = libraryItems.querySelector('button:not([disabled])');
    if (first) first.focus();
  }
  function loadLibrary(action, data, push) {
    closeDetails(false);
    pendingLibraryItem = null;
    document.getElementById('library-confirm').hidden = true;
    libraryStatus.textContent = 'Carregando…';
    data.source = source;
    var sequence = ++libraryRequest;
    sendControl(action, data).then(function (result) {
      if (sequence !== libraryRequest) return;
      if (push) libraryHistory.push({title: document.getElementById('library-path').textContent, items: libraryEntries});
      else libraryHistory = [];
      libraryEntries = result.items || [];
      document.getElementById('library-path').textContent = result.title || 'Busca';
      drawLibrary();
      if (push || data.query) focusFirstResult();
    }).catch(function (error) { if (sequence === libraryRequest) libraryStatus.textContent = error.message; });
  }
  function searchCurrent() {
    closeDetails(false);
    var query = document.getElementById('library-query').value.trim();
    document.getElementById('stremio-discover').hidden = source !== 'stremio';
    if (source === 'stremio' && query.length === 1) {
      libraryRequest++;
      libraryHistory = []; libraryEntries = []; libraryItems.textContent = '';
      libraryBack.hidden = true;
      libraryStatus.textContent = 'Digite ao menos duas letras para buscar no Stremio.';
      return;
    }
    var payload = {query: query};
    if (source === 'stremio') {
      payload.kind = document.getElementById('stremio-kind').value;
      payload.shelf = document.getElementById('stremio-shelf').value;
    }
    loadLibrary('search', payload, false);
  }
  document.getElementById('stremio-kind').addEventListener('change', searchCurrent);
  document.getElementById('stremio-shelf').addEventListener('change', function () {
    document.getElementById('library-query').value = '';
    searchCurrent();
  });
  Array.prototype.forEach.call(document.querySelectorAll('.source-tab'), function (button) {
    button.addEventListener('click', function () {
      source = button.getAttribute('data-source');
      Array.prototype.forEach.call(document.querySelectorAll('.source-tab'), function (other) {
        other.setAttribute('aria-pressed', other === button ? 'true' : 'false');
      });
      document.querySelector('label[for="library-query"]').textContent = 'Buscar em ' + button.textContent;
      searchCurrent();
    });
  });
  document.getElementById('library-confirm-cancel').addEventListener('click', function () {
    pendingLibraryItem = null;
    document.getElementById('library-confirm').hidden = true;
  });
  document.getElementById('library-confirm-open').addEventListener('click', function () {
    if (!pendingLibraryItem) return;
    var selectedItem = pendingLibraryItem;
    var oldSession = session;
    var button = this;
    button.disabled = true;
    libraryStatus.textContent = 'Abrindo vídeo no celular…';
    sendControl('select', {id: selectedItem.id, source: source}).then(function () {
      waitingForNext = true;
      nextOriginSession = oldSession;
      clearPlayer();
      libraryPanel.hidden = true;
      document.getElementById('library-toggle').textContent = 'Abrir busca';
      pendingLibraryItem = null;
      document.getElementById('library-confirm').hidden = true;
    }).catch(function (error) { libraryStatus.textContent = error.message; })
      .then(function () { button.disabled = false; });
  });
  document.getElementById('library-toggle').addEventListener('click', function () {
    libraryPanel.hidden = !libraryPanel.hidden;
    this.textContent = libraryPanel.hidden ? 'Abrir busca' : 'Fechar busca';
    if (!libraryPanel.hidden) searchCurrent();
    else { libraryRequest++; closeDetails(false); }
  });
  document.getElementById('library-root').addEventListener('click', searchCurrent);
  libraryBack.addEventListener('click', function () {
    if (!libraryHistory.length) return;
    libraryRequest++;
    closeDetails(false);
    var previous = libraryHistory.pop();
    document.getElementById('library-path').textContent = previous.title;
    libraryEntries = previous.items;
    drawLibrary();
  });
  libraryMore.addEventListener('click', showEntries);
  document.getElementById('library-search').addEventListener('keydown', function (event) {
    if ((event.key === 'ArrowDown' || event.keyCode === 40) && libraryItems.querySelector('button:not([disabled])')) {
      event.preventDefault();
      focusFirstResult();
    }
  });
  document.getElementById('library-search').addEventListener('submit', function (event) {
    event.preventDefault();
    var query = document.getElementById('library-query').value.trim();
    if (source !== 'downloads' && query.length > 0 && query.length < 2) { libraryStatus.textContent = 'Digite ao menos duas letras.'; return; }
    searchCurrent();
  });
  function populateTracks(element, tracks, empty) {
    element.textContent = '';
    function add(value, label) { var option = document.createElement('option'); option.value = value; option.textContent = label; element.appendChild(option); }
    add(-1, empty);
    tracks.forEach(function (track) { add(track.id, track.label); });
  }
  function updateSettings(state) {
    settings.hidden = !(state.phase === 'Configure' && state.webConfigure);
    if (settings.hidden || settingsSession === state.session) return;
    if (samsungFull()) samsungExit();
    settingsSession = state.session;
    settingsError.textContent = '';
    var form = settingsForm.elements;
    var defaults = state.defaults || {};
    populateTracks(form.audio, state.audioTracks || [], 'Sem áudio');
    populateTracks(form.subtitle, state.subtitleTracks || [], 'Nenhuma');
    form.profile.value = defaults.profile || 'Balanced';
    form.profile.querySelector('option[value="CopyVideo"]').disabled = !state.canCopy;
    form.height.value = [0,480,720,1080,1440,2160].indexOf(defaults.height) >= 0 ? defaults.height : 1080;
    form.bitrate.value = defaults.bitrate >= 500 ? defaults.bitrate : 5500;
    form.fps.value = defaults.fps || 0;
    form.audio.value = typeof defaults.audio === 'number' ? defaults.audio : ((state.audioTracks || [])[0] || {id:-1}).id;
    form.subtitle.value = typeof defaults.subtitle === 'number' ? defaults.subtitle : -1;
    form.audioFormat.value = defaults.audioFormat || 'Aac';
    form.channels.value = typeof defaults.channels === 'number' ? defaults.channels : 2;
    form.audioRate.value = defaults.audioRate || 160;
    form.container.value = defaults.container || 'Mp4';
    form.sourceBitrate.checked = !!defaults.sourceBitrate;
    form.sourceBitrate.disabled = !state.hasVideoRate;
    form.sourceAudio.checked = !!defaults.sourceAudio;
    form.keep.checked = defaults.keep !== false;
    form.mp4.checked = defaults.mp4 !== false;
    form.captionMode.value = defaults.progressive ? 'progressive' : defaults.browser === false ? 'burn' : 'browser';
    document.getElementById('settings-start').disabled = false;
    settings.scrollIntoView();
    if (samsung) document.getElementById('setting-profile').focus();
  }
  settingsForm.addEventListener('submit', function (event) {
    event.preventDefault();
    var form = settingsForm.elements;
    var data = {profile:form.profile.value, height:Number(form.height.value), bitrate:Number(form.bitrate.value),
      fps:Number(form.fps.value), audio:Number(form.audio.value), subtitle:Number(form.subtitle.value),
      audioFormat:form.audioFormat.value, channels:Number(form.channels.value), audioRate:Number(form.audioRate.value),
      container:form.container.value, sourceBitrate:form.sourceBitrate.checked, sourceAudio:form.sourceAudio.checked,
      keep:form.keep.checked, mp4:form.mp4.checked, browser:form.captionMode.value === 'browser',
      progressive:form.captionMode.value === 'progressive'};
    settingsError.textContent = '';
    var button = document.getElementById('settings-start');
    button.disabled = true;
    sendControl('configure', data).then(function () { settings.hidden = true; })
      .catch(function (error) { settingsError.textContent = error.message; button.disabled = false; });
  });

  function poll() {
    fetch('status', { cache: 'no-store' }).then(function (res) {
      if (!res.ok) throw new Error('status');
      return res.json();
    }).then(render).catch(function () {
      setConnection(false);
      status.textContent = waitingForNext ? 'Preparando o próximo episódio no celular…' : 'Sem conexão com o celular. Verifique o Wi-Fi e o Estúdio de TV.';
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
  prepare.addEventListener('click', function () {
    if (!/^[a-z0-9]{12}$/.test(session || '') || prepareRequest) return;
    var requestedSession = session;
    prepareRequest = true;
    prepareError = '';
    prepare.disabled = true;
    prepareStatus.textContent = 'Solicitando download…';
    fetch('control/' + requestedSession + '/prepare', { method: 'POST', cache: 'no-store' })
      .then(function (res) { if (!res.ok) throw new Error('prepare'); })
      .catch(function () {
        if (session !== requestedSession) return;
        prepareError = 'Não foi possível solicitar o download. Tente novamente.';
        prepareStatus.textContent = prepareError;
        prepare.disabled = false;
      }).then(function () { prepareRequest = false; });
  });
  nextButton.addEventListener('click', function () {
    if (!/^[a-z0-9]{12}$/.test(session || '')) return;
    var requestedSession = session;
    nextButton.disabled = true;
    fetch('control/' + requestedSession + '/next', { method: 'POST', cache: 'no-store' }).then(function (res) {
      if (!res.ok) throw new Error('next');
      waitingForNext = true;
      nextOriginSession = requestedSession;
      nextButton.hidden = true;
      clearPlayer();
      status.textContent = 'Preparando o próximo episódio no celular…';
    }).catch(function () {
      status.textContent = 'Não foi possível avançar. Verifique o celular e tente novamente.';
    }).then(function () { nextButton.disabled = false; });
  });
  play.addEventListener('click', function () {
    if (playback) watch(playback, isHls(selected) && selectedManifest !== manifest ? video.currentTime : 0);
  });
  alternate.addEventListener('click', function () {
    watch(modeBeforeError === 'native-hls' ? 'js-hls' : 'native-hls');
  });
  mp4.addEventListener('click', function () { watch('mp4'); });
  if (samsung) {
    document.addEventListener('keydown', function (event) {
      var code = event.keyCode;
      var back = code === 10009 || event.key === 'Escape' ||
        (event.key === 'Backspace' && !/^(INPUT|TEXTAREA)$/.test(document.activeElement.tagName));
      if (!samsungFull()) {
        if (back && artScreen.hidden && previewPanel.hidden &&
            (document.getElementById('library-confirm').hidden === false || titleItem ||
             !libraryPanel.hidden || samsungLauncher)) {
          event.preventDefault();
          event.stopImmediatePropagation();
          if (!document.getElementById('library-confirm').hidden) document.getElementById('library-confirm-cancel').click();
          else if (titleItem) closeDetails(true);
          else if (!libraryBack.hidden && !libraryPanel.hidden) libraryBack.click();
          else if (!libraryPanel.hidden) { document.getElementById('library-toggle').click(); document.getElementById('library-toggle').focus(); }
          else window.history.back();
        }
        return;
      }
      var key = event.key;
      if (!(back || /^(Enter|ArrowLeft|ArrowRight|MediaPlayPause|MediaPlay|MediaPause)$/.test(key) ||
            [13, 37, 39, 415, 19, 10252].indexOf(code) !== -1)) return;
      event.preventDefault();
      event.stopImmediatePropagation();
      if (back) { samsungExit(); return; }
      if (key === 'ArrowLeft' || code === 37) samsungSeek(-10);
      else if (key === 'ArrowRight' || code === 39) samsungSeek(10);
      else if (!event.repeat && samsungFailure.hidden) {
        if (key === 'MediaPause' || code === 19 || (!video.paused && key !== 'MediaPlay' && code !== 415)) {
          video.pause();
          samsungMessage('Pausado');
        } else {
          video.play().catch(function () { if (video.error) fail(); });
          samsungMessage('Reproduzindo');
        }
      }
    }, true);
  }
  // Some TV engines do not provide spatial focus navigation.
  if (samsung || navigator.userAgent.indexOf('LumeTelaAndroidTV') >= 0) {
    document.addEventListener('keydown', function (event) {
      var direction = event.key;
      if (['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown'].indexOf(direction) < 0) return;
      var active = document.activeElement;
      if (!active || event.defaultPrevented || /^(SELECT|VIDEO)$/.test(active.tagName)) return;
      if (/^(INPUT|TEXTAREA)$/.test(active.tagName) &&
          (!samsung || direction === 'ArrowLeft' || direction === 'ArrowRight')) return;
      if (active === document.body || active === document.documentElement) {
        var first = Array.prototype.find.call(document.querySelectorAll('button:not([disabled]),a[href],input:not([disabled]),select:not([disabled])'), function (node) {
          var rect = node.getBoundingClientRect();
          return rect.width && rect.height && getComputedStyle(node).visibility !== 'hidden';
        });
        if (first) { event.preventDefault(); first.focus(); }
        return;
      }
      var current = active.getBoundingClientRect();
      var cx = current.left + current.width / 2, cy = current.top + current.height / 2;
      var horizontal = direction === 'ArrowLeft' || direction === 'ArrowRight';
      var sign = direction === 'ArrowLeft' || direction === 'ArrowUp' ? -1 : 1;
      var best = null, bestScore = Infinity;
      Array.prototype.forEach.call(document.querySelectorAll('button:not([disabled]),a[href],input:not([disabled]),select:not([disabled]),video'), function (node) {
        if (node === active) return;
        var rect = node.getBoundingClientRect();
        if (!rect.width || !rect.height || getComputedStyle(node).visibility === 'hidden') return;
        var dx = rect.left + rect.width / 2 - cx, dy = rect.top + rect.height / 2 - cy;
        var primary = horizontal ? dx : dy, secondary = horizontal ? dy : dx;
        if (primary * sign <= 1) return;
        var score = Math.abs(primary) + Math.abs(secondary) * 2.3;
        if (score < bestScore) { best = node; bestScore = score; }
      });
      if (best) {
        event.preventDefault();
        best.focus();
        try { best.scrollIntoView({block: 'nearest', inline: 'nearest'}); } catch (_) { best.scrollIntoView(); }
      }
    });
  }
  poll();
}());
