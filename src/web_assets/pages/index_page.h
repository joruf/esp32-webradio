// index.html file in raw data format for PROGMEM
// NOTE: We have to try to save load requests on startup, otherwise the CPU could hang
// "=====( CONTENT )====="; Equal chars required as terminating char
// BASE64 Glyphicons: https://andrew.hedges.name/experiments/glyphicons/
/*
<div class="panel panel-default">
	<div class="panel-heading">Webradio Control</div>
	<div class="panel-body">
	</div>
</div>
					<li><a href="mp3stream.html"><span class="btn btn-primary"><img class="icon" src="data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAABo...............==" /> MP3 Player</span></a></li>
 */

const char index_html[] PROGMEM = R"=====(
<!DOCTYPE html>
<html prefix="og: http://purl.org/dc/elements/1.1/" lang="en-EN">
	<head>
		<meta http-equiv="content-type" content="text/html; charset=ISO-8859-1">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
		<!--
		<link rel="icon" href="favicon.ico" type="image/x-icon">
		<link rel="icon" href="favicon.ico" type="image/png">
		-->

		<link rel="stylesheet" type="text/css" href="app.css" />

		<title>Webradio</title>
	</head>
	
	<body itemscope itemtype="http://schema.org/WebPage">	
@include_nav@

<div id="body" class="container sound-page">
			<header class="sound-page-header">
				<h1>Webradio</h1>
				<p class="sound-page-lead">Live metadata, playback control, station presets and display controls in one dashboard.</p>
			</header>
			<div class="sound-studio">
			<div class="row panel panel-default sound-card">
				<div class="panel-heading">Playback</div>

				<div class="panel-body webradio-control-body">
					<div class="webradio-control-toolbar">
						<label for="index-volume" class="webradio-control-label">Volume</label>
						<span class="webradio-volume-value"><span id="index-volume-value">0</span>%</span>
						<input type="range" class="form-control webradio-control-slider" id="index-volume" min="0" max="100" step="5" value="0" autocomplete="off" data-volume-control="1">
						<div class="webradio-playback-actions">
							<button id="play" type="button" class="btn btn-success"><span class="btn-icon" aria-hidden="true">&#9654;</span> Play</button>
							<button id="stop" type="button" class="btn btn-danger"><span class="btn-icon" aria-hidden="true">&#9209;</span> Stop</button>
						</div>
					</div>
				</div>
			</div>

			<div class="row panel panel-default sound-card">
				<div class="panel-heading webradio-meta-heading">
					<span class="webradio-meta-main">Webradio Control <small><span id="datelabel">DD.MM.YYYY</span></small></span>
					<span class="webradio-live-meta">
						<span class="webradio-live-pill" id="live-stream-kbps">Stream: 0 kbps</span>
					</span>
				</div>
				<div class="panel-body">
					<span id="statlabel" style="color: red;">Lade Sender...</span> |
					<a id="youtubelink" class="youtube-title-link" href="#" title="Open YouTube search" target="_blank" rel="noopener noreferrer">
							<span id="songlabel">Lade Titel...</span>
					</a>
					<div id="title-history" class="title-history-table" aria-live="polite">
						<div class="title-history-empty">No songs recognized yet.</div>
					</div>
				</div>
			</div>

			<div class="row panel panel-default sound-card">
				<div class="panel-heading">Radio Channel List<br /><small>Click on a radio station to change the channel or insert a new stream</small></div>
				<div class="panel-body">

					<div class="input-group">
						<span class="input-group-btn">
							<button id="setstat" type="button" class="btn btn-regular"><span class="btn-icon" aria-hidden="true">&#9654;</span> Play Stream</button>
						</span>
						<input id="station" class="form-control" placeholder="Insert a radio stream">
					</div>
					<br /><br />

					<div class="webradio-preset-browser">
						<div class="webradio-preset-browser-head">
							<strong>Available presets</strong>
						</div>
						<div id="preset-modern-list" class="webradio-preset-modern-list" aria-live="polite"></div>
					</div>

					<select id="preset" class="form-control webradio-preset-list" size="10" style="display:none;">
						<option value="-1">-- Select --</option>
					</select>
				</div>
			</div>

			<div class="row panel panel-default sound-card">
				<div class="panel-heading">Display</div>
				<div class="panel-body webradio-display-body">
					<button id="backlight_on" type="button" class="btn btn-warning"><span class="btn-icon" aria-hidden="true">&#9728;</span> Display On</button>
					<button id="backlight_off" type="button" class="btn btn-regular"><span class="btn-icon" aria-hidden="true">&#9790;</span> Display Off</button>
				</div>
			</div>

			</div>
		</div>
	
		<script src="app.js"></script>
	</body>
</html>

)=====";
