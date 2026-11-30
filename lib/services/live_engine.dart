import 'dart:async';
import 'dart:io';

import 'package:flutter/widgets.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';
import 'package:video_player/video_player.dart' as vp;

import 'player_tuning.dart';

/// Canlı yayın motoru soyutlaması.
///
/// Android/Fire TV tarafında ExoPlayer (Media3), masaüstünde libmpv kullanılır.
/// Ekranlar yalnızca bu arayüzü tanır.
abstract class LiveEngine {
  factory LiveEngine() {
    if (Platform.isAndroid) return ExoLiveEngine();
    return MpvLiveEngine();
  }

  Stream<bool> get buffering;
  Stream<String> get error;
  Stream<bool> get completed;
  Stream<bool> get playing;
  Stream<Duration> get position;

  /// Ses/altyazı parça seçimi bu motorda destekleniyor mu.
  bool get supportsTracks;

  /// Parça seçici için media_kit oynatıcısı; desteklenmiyorsa null.
  Player? get mpvPlayer;

  Future<void> open(
    String url,
    Map<String, String>? headers, {
    bool play = true,
  });

  Future<void> setHwDec(bool enabled);

  Widget buildVideo({required BoxFit fit});

  Future<void> dispose();
}

/// Masaüstü motoru: media_kit / libmpv.
class MpvLiveEngine implements LiveEngine {
  MpvLiveEngine() {
    _player = Player(
      configuration: const PlayerConfiguration(
        bufferSize: 16 * 1024 * 1024,
      ),
    );
    _controller = VideoController(_player);
    unawaited(tunePlayer(_player, live: true));
  }

  late final Player _player;
  late final VideoController _controller;

  @override
  Stream<bool> get buffering => _player.stream.buffering;

  @override
  Stream<String> get error => _player.stream.error;

  @override
  Stream<bool> get completed => _player.stream.completed;

  @override
  Stream<bool> get playing => _player.stream.playing;

  @override
  Stream<Duration> get position => _player.stream.position;

  @override
  bool get supportsTracks => true;

  @override
  Player? get mpvPlayer => _player;

  @override
  Future<void> open(
    String url,
    Map<String, String>? headers, {
    bool play = true,
  }) {
    return _player.open(Media(url, httpHeaders: headers), play: play);
  }

  @override
  Future<void> setHwDec(bool enabled) => setHwDecFor(_player, enabled);

  @override
  Widget buildVideo({required BoxFit fit}) {
    return Video(
      controller: _controller,
      controls: NoVideoControls,
      fit: fit,
    );
  }

  @override
  Future<void> dispose() async {
    await _player.dispose();
  }
}

/// Android/Fire TV motoru: ExoPlayer (Media3).
class ExoLiveEngine implements LiveEngine {
  final StreamController<bool> _buffering = StreamController<bool>.broadcast();
  final StreamController<String> _error = StreamController<String>.broadcast();
  final StreamController<bool> _completed = StreamController<bool>.broadcast();
  final StreamController<bool> _playing = StreamController<bool>.broadcast();
  final StreamController<Duration> _position =
      StreamController<Duration>.broadcast();
  final ValueNotifier<int> _revision = ValueNotifier<int>(0);

  vp.VideoPlayerController? _controller;
  bool _lastBuffering = false;
  bool _lastPlaying = false;
  bool _lastCompleted = false;

  @override
  Stream<bool> get buffering => _buffering.stream;

  @override
  Stream<String> get error => _error.stream;

  @override
  Stream<bool> get completed => _completed.stream;

  @override
  Stream<bool> get playing => _playing.stream;

  @override
  Stream<Duration> get position => _position.stream;

  @override
  bool get supportsTracks => false;

  @override
  Player? get mpvPlayer => null;

  @override
  Future<void> open(
    String url,
    Map<String, String>? headers, {
    bool play = true,
  }) async {
    await _release();
    final controller = vp.VideoPlayerController.networkUrl(
      Uri.parse(url),
      httpHeaders: headers ?? const <String, String>{},
    );
    _controller = controller;
    controller.addListener(_onValue);
    try {
      await controller.initialize();
      if (play) await controller.play();
      _revision.value++;
    } catch (e) {
      _error.add(e.toString());
    }
  }

  void _onValue() {
    final controller = _controller;
    if (controller == null) return;
    final value = controller.value;
    if (value.isBuffering != _lastBuffering) {
      _lastBuffering = value.isBuffering;
      if (!_buffering.isClosed) _buffering.add(value.isBuffering);
    }
    if (value.isPlaying != _lastPlaying) {
      _lastPlaying = value.isPlaying;
      if (!_playing.isClosed) _playing.add(value.isPlaying);
    }
    if (value.isCompleted != _lastCompleted) {
      _lastCompleted = value.isCompleted;
      if (!_completed.isClosed) _completed.add(value.isCompleted);
    }
    if (value.hasError && !_error.isClosed) {
      _error.add(value.errorDescription ?? 'Oynatma hatası');
    }
    if (!_position.isClosed) _position.add(value.position);
  }

  @override
  Future<void> setHwDec(bool enabled) async {
    // ExoPlayer donanım çözücüyü kendi seçer; ek ayar gerekmez.
  }

  @override
  Widget buildVideo({required BoxFit fit}) {
    return ValueListenableBuilder<int>(
      valueListenable: _revision,
      builder: (context, _, __) {
        final controller = _controller;
        if (controller == null || !controller.value.isInitialized) {
          return const SizedBox.expand();
        }
        return FittedBox(
          fit: fit,
          clipBehavior: Clip.hardEdge,
          child: SizedBox(
            width: controller.value.size.width,
            height: controller.value.size.height,
            child: vp.VideoPlayer(controller),
          ),
        );
      },
    );
  }

  Future<void> _release() async {
    final controller = _controller;
    _controller = null;
    if (controller == null) return;
    controller.removeListener(_onValue);
    await controller.dispose();
  }

  @override
  Future<void> dispose() async {
    await _release();
    await _buffering.close();
    await _error.close();
    await _completed.close();
    await _playing.close();
    await _position.close();
    _revision.dispose();
  }
}
