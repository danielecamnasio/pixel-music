package com.zionhuang.music.playback

/**
 * Local page hosting the standard YouTube IFrame player.
 * https://developers.google.com/youtube/iframe_api_reference
 *
 * Every event carries the token of the load request it belongs to, so that late events of a
 * previous track can be ignored.
 */
internal object OnlinePlayerPage {
    const val BRIDGE = "MusicBridge"

    fun load(videoId: String, startSeconds: Long, autoplay: Boolean, token: Int): String? =
        // The identifier ends up in a script: accept nothing but a well-formed one.
        if (OfficialMusicLink.track(videoId) == null) null
        else "music.load('$videoId',${startSeconds.coerceAtLeast(0)},$autoplay,$token)"

    fun play() = "music.play()"
    fun pause() = "music.pause()"

    val html = """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#player{margin:0;width:100%;height:100%;background:#000;overflow:hidden;border:0}</style>
</head>
<body>
<div id="player"></div>
<script>
var music = (function () {
  var player = null, apiReady = false, ready = false, wanted = null, token = 0, started = false;
  function start() {
    if (player) {
      if (!ready) return;
      var request = {videoId: wanted.id, startSeconds: wanted.start};
      if (wanted.autoplay) player.loadVideoById(request); else player.cueVideoById(request);
      return;
    }
    if (!apiReady) return;
    var created = wanted;
    player = new YT.Player('player', {
      width: '100%', height: '100%', videoId: wanted.id,
      playerVars: {autoplay: wanted.autoplay ? 1 : 0, start: wanted.start, playsinline: 1, fs: 0,
                   origin: location.origin},
      events: {
        onReady: function () {
          ready = true;
          // Another track may have been selected, or playback paused, while the player was loading.
          if (wanted !== created) start();
          else if (!wanted.autoplay) player.pauseVideo();
        },
        onStateChange: function (e) {
          if (e.data === 1) started = true;
          // A track that has not started cannot have ended: this is about the previous one.
          if (e.data === 0 && !started) return;
          MusicBridge.onState(token, e.data);
          progress();
        },
        onError: function (e) { MusicBridge.onError(token, e.data); }
      }
    });
  }
  function progress() {
    if (ready) MusicBridge.onProgress(token, player.getCurrentTime() || 0, player.getDuration() || 0);
  }
  setInterval(function () { if (ready && player.getPlayerState() === 1) progress(); }, 500);
  return {
    load: function (id, start_, autoplay, token_) {
      wanted = {id: id, start: start_, autoplay: autoplay};
      token = token_;
      started = false;
      start();
    },
    play: function () { if (wanted) wanted.autoplay = true; if (ready) player.playVideo(); },
    pause: function () { if (wanted) wanted.autoplay = false; if (ready) player.pauseVideo(); },
    apiReady: function () { apiReady = true; if (wanted) start(); },
    scriptError: function () { MusicBridge.onScriptError(); }
  };
})();
function onYouTubeIframeAPIReady() { music.apiReady(); }
MusicBridge.onPageReady();
</script>
<script src="https://www.youtube.com/iframe_api" onerror="music.scriptError()"></script>
</body>
</html>
""".trim()
}
