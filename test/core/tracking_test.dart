import 'package:flutter_test/flutter_test.dart';
import 'package:mailspring_mobile/core/json.dart';
import 'package:mailspring_mobile/core/message_body.dart';
import 'package:mailspring_mobile/core/tracking.dart';

void main() {
  const server = 'https://link.api.example.com';

  test('open token matches the desktop encoder', () {
    // encodeOpenTrackingToken() from open-tracking-composer-extension.ts, run under Node.
    expect(
      Tracking.openToken('0E6A8F7C-1D2B-4C3D-9E8F-ABCDEF123456@getmailspring.com', '3f9a01bc', 'ali@example.com'),
      'eyJtZXNzYWdlSWQiOiIwRTZBOEY3Qy0xRDJCLTRDM0QtOUU4Ri1BQkNERUYxMjM0NTZAZ2V0bWFpbHNwcmluZy5jb20iLCJhY2NvdW50SWQiOiIzZjlhMDFiYyIsInJlY2lwaWVudCI6ImFsaUBleGFtcGxlLmNvbSJ9',
    );
    expect(
      Tracking.openToken('X@getmailspring.com', '3f9a01bc', null),
      'eyJtZXNzYWdlSWQiOiJYQGdldG1haWxzcHJpbmcuY29tIiwiYWNjb3VudElkIjoiM2Y5YTAxYmMifQ',
    );
  });

  test('encodeURIComponent matches JavaScript', () {
    expect(Tracking.encodeURIComponent('YWxpQGV4YW1wbGUuY29t'), 'YWxpQGV4YW1wbGUuY29t');
    expect(Tracking.encodeURIComponent('https://example.com/a?b=1&c=ş'), 'https%3A%2F%2Fexample.com%2Fa%3Fb%3D1%26c%3D%C5%9F');
    expect(Tracking.encodeURIComponent("a b!~*'()"), "a%20b!~*'()");
    expect(Tracking.encodeURIComponent('+/='), '%2B%2F%3D');
  });

  test('link href has the desktop format', () {
    expect(
      Tracking.linkHref(server, 'M@getmailspring.com', 0, 'https://example.com/', 'ali@example.com'),
      '$server/link/M@getmailspring.com/0?redirect=https%3A%2F%2Fexample.com%2F&recipient=YWxpQGV4YW1wbGUuY29t',
    );
  });

  test('link metadata lists every link in order', () {
    expect(
      jsonStringify(Tracking.linkMetadata(server, 'M@getmailspring.com', ['https://a.com', 'https://b.com'])),
      '{"uid":"M@getmailspring.com","links":['
      '{"url":"https://a.com","click_count":0,"click_data":[],"redirect_url":"$server/link/M@getmailspring.com/0?redirect=https%3A%2F%2Fa.com"},'
      '{"url":"https://b.com","click_count":0,"click_data":[],"redirect_url":"$server/link/M@getmailspring.com/1?redirect=https%3A%2F%2Fb.com"}]}',
    );
    expect(
      jsonStringify(Tracking.openMetadata('M@getmailspring.com')),
      '{"open_count":0,"open_data":[],"uid":"M@getmailspring.com"}',
    );
  });

  test('json quotes like JSON.stringify', () {
    expect(jsonQuote('a/b "c" \\ ğ\n\u0001'), r'"a/b \"c\" \\ ğ\n\u0001"');
  });

  test('body finds links and escapes text', () {
    final body = MessageBody('Fiyat <listesi> & detay: https://example.com/a?b=1&c=2.\nİkinci: http://x.org)');
    expect(body.links, ['https://example.com/a?b=1&c=2', 'http://x.org']);
    final html = body.html();
    expect(html, contains('Fiyat &lt;listesi&gt; &amp; detay: '));
    expect(html, contains('<a href="https://example.com/a?b=1&amp;c=2">https://example.com/a?b=1&amp;c=2</a>.<br>İkinci: '));
    final tracked = body.html(href: (i, _) => '$server/link/M/$i', trailer: '<img alt="" src="p">');
    expect(tracked, contains('href="$server/link/M/1"'));
    expect(tracked, endsWith('</div><img alt="" src="p">'));
    expect(tracked, isNot(contains('href="https://example.com')));
  });
}
