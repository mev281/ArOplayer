import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';

import '../models/media_item.dart';
import 'player_tuning.dart';

/// Canlı yayın oynatıcısının uygulama genelinde tek örneği.
///
/// Canlı TV ekranından ana sayfaya dönüldüğünde oynatıcı kapatılmaz;
/// yayın arka planda devam eder ve ana sayfa menüsünün arkasında görünür.
class LivePlayback {
  LivePlayback._();

  static final LivePlayback instance = LivePlayback._();

  /// Canlı TV ekranı ön planda mı (video yüzeyi orada mı çiziliyor).
  final ValueNotifier<bool> foreground = ValueNotifier<bool>(false);

  /// Oynatıcıda açık bir yayın var mı.
  final ValueNotifier<bool> hasMedia = ValueNotifier<bool>(false);

  final ValueNotifier<bool> muted = ValueNotifier<bool>(false);
  final ValueNotifier<double> volume = ValueNotifier<double>(100);

  Player? _player;
  VideoController? _controller;
  MediaItem? _current;
  double _lastVolume = 100;

  MediaItem? get current => _current;

  Player get player {
    final existing = _player;
    if (existing != null) return existing;
    final created = Player(
      configuration: const PlayerConfiguration(
        bufferSize: 16 * 1024 * 1024,
      ),
    );
    _player = created;
    unawaited(tunePlayer(created, live: true));
    return created;
  }

  VideoController get controller {
    final existing = _controller;
    if (existing != null) return existing;
    final created = VideoController(player);
    _controller = created;
    return created;
  }

  Future<void> open(MediaItem item, {bool play = true}) async {
    _current = item;
    hasMedia.value = true;
    await player.open(
      Media(item.url, httpHeaders: item.httpHeaders),
      play: play,
    );
  }

  Future<void> setVolume(double value) async {
    final clamped = value.clamp(0.0, 100.0).toDouble();
    volume.value = clamped;
    if (clamped > 0) {
      _lastVolume = clamped;
      muted.value = false;
    } else {
      muted.value = true;
    }
    await player.setVolume(clamped);
  }

  Future<void> toggleMute() async {
    if (muted.value) {
      final restore = _lastVolume <= 0 ? 100.0 : _lastVolume;
      volume.value = restore;
      muted.value = false;
      await player.setVolume(restore);
      return;
    }
    if (volume.value > 0) _lastVolume = volume.value;
    volume.value = 0;
    muted.value = true;
    await player.setVolume(0);
  }

  /// Yayını durdurur (VOD açıldığında çağrılır).
  Future<void> stop() async {
    _current = null;
    hasMedia.value = false;
    final existing = _player;
    if (existing == null) return;
    await existing.stop();
  }

  Future<void> dispose() async {
    await _player?.dispose();
    _player = null;
    _controller = null;
    _current = null;
    hasMedia.value = false;
  }
}
