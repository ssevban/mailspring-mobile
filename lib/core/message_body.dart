/// A plain-text body as typed on the phone, split into text and links so the same body can
/// be rendered once with the original links (the sender's own Sent copy) and once per
/// recipient with tracking redirects and pixel, like the desktop's per-recipient bodies.
class MessageBody {
  MessageBody(this.plainText) : segments = _split(plainText);

  final String plainText;
  final List<Segment> segments;

  List<String> get links => [for (final s in segments) if (s is LinkSegment) s.url];

  String html({String Function(int index, String url)? href, String trailer = ''}) {
    var linkIndex = 0;
    final content = segments.map((segment) {
      switch (segment) {
        case TextSegment(:final text):
          return escape(text).replaceAll('\r\n', '\n').replaceAll('\n', '<br>');
        case LinkSegment(:final url):
          final index = linkIndex++;
          final target = href == null ? url : href(index, url);
          return '<a href="${escape(target)}">${escape(url)}</a>';
      }
    }).join();
    return '<div>$content</div>$trailer';
  }

  // http(s) URLs; trailing punctuation that usually ends a sentence is left out.
  static final _url = RegExp(r'''https?://[^\s<>"]+[^\s<>".,;:!?)\]'}]''', caseSensitive: false);

  static List<Segment> _split(String text) {
    final result = <Segment>[];
    var last = 0;
    for (final match in _url.allMatches(text)) {
      if (match.start > last) result.add(TextSegment(text.substring(last, match.start)));
      result.add(LinkSegment(match.group(0)!));
      last = match.end;
    }
    if (last < text.length) result.add(TextSegment(text.substring(last)));
    return result;
  }

  static String escape(String value) =>
      value.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;');
}

sealed class Segment {}

final class TextSegment extends Segment {
  TextSegment(this.text);
  final String text;
}

final class LinkSegment extends Segment {
  LinkSegment(this.url);
  final String url;
}
