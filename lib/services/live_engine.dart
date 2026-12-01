import 'dart:async';

import 'package:flutter/widgets.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';

import 'player_tuning.dart';

/// Canlı yayın motoru soyutlaması.
///
/// Tüm platformlarda (Android/Fire TV ve masaüstü) ilk sürümdeki motor
/// kullanılır: media_kit / libmpv. Ekranlar yalnızca bu arayüzü tanır.
abstract class LiveEngine {
  factory LiveEngine() => MpvLiveEngine();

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

/// media_kit / libmpv motoru (ilk sürümün motoru, tüm platformlarda).
class MpvLiveEngine implements LiveEngine {
  MpvLiveEngine() {
    _player = Player(
      configuration: const PlayerConfiguration(
        bufferSize: 32 * 1024 * 1024,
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
