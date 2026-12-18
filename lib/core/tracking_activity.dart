import 'tracking.dart';

class TrackingEvent {
  TrackingEvent(this.timestamp, this.recipient, this.url);

  final int timestamp;
  final String recipient;
  final String? url;
}

class TrackedMessage {
  TrackedMessage({
    required this.headerMessageId,
    required this.opens,
    required this.clicks,
    required this.linkCount,
    required this.sentAt,
  });

  final String headerMessageId;
  final List<TrackingEvent> opens;
  final List<TrackingEvent> clicks;
  final int linkCount;

  /// When the metadata reached the server, i.e. roughly when the message was sent.
  final int sentAt;

  int get lastActivity => [...opens, ...clicks].fold(0, (max, e) => e.timestamp > max ? e.timestamp : max);
}

/// Groups the open-tracking and link-tracking metadata of an account by message.
abstract final class TrackingActivity {
  static List<TrackedMessage> fromMetadata(List<Map<String, dynamic>> objects) {
    final opens = <String, List<TrackingEvent>>{};
    final clicks = <String, List<TrackingEvent>>{};
    final linkCounts = <String, int>{};
    final createdAt = <String, int>{};

    for (final obj in objects) {
      final value = obj['value'];
      if (value is! Map) continue;
      final uid = value['uid'];
      if (uid is! String || uid.isEmpty) continue;
      final timestamp = (obj['timestamp'] as num?)?.toInt() ?? 0;
      if (timestamp > 0) {
        final known = createdAt[uid];
        createdAt[uid] = known == null || timestamp < known ? timestamp : known;
      }
      switch (obj['plugin_id']) {
        case openTrackingPlugin:
          final list = opens.putIfAbsent(uid, () => []);
          for (final e in (value['open_data'] as List?) ?? const []) {
            list.add(TrackingEvent((e['timestamp'] as num).toInt(), (e['recipient'] as String?) ?? '', null));
          }
        case linkTrackingPlugin:
          final list = clicks.putIfAbsent(uid, () => []);
          final links = (value['links'] as List?) ?? const [];
          linkCounts[uid] = links.length;
          for (final link in links) {
            for (final e in (link['click_data'] as List?) ?? const []) {
              list.add(TrackingEvent((e['timestamp'] as num).toInt(), (e['recipient'] as String?) ?? '', link['url'] as String?));
            }
          }
      }
    }

    int newestFirst(TrackingEvent a, TrackingEvent b) => b.timestamp.compareTo(a.timestamp);
    final messages = {...opens.keys, ...clicks.keys}
        .map((uid) => TrackedMessage(
              headerMessageId: uid,
              opens: (opens[uid] ?? [])..sort(newestFirst),
              clicks: (clicks[uid] ?? [])..sort(newestFirst),
              linkCount: linkCounts[uid] ?? 0,
              sentAt: createdAt[uid] ?? 0,
            ))
        .toList();
    int latest(TrackedMessage m) => m.lastActivity > m.sentAt ? m.lastActivity : m.sentAt;
    return messages..sort((a, b) => latest(b).compareTo(latest(a)));
  }
}
