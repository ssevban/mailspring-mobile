/// Builds JSON text the way JavaScript's JSON.stringify does: keys in insertion order, "/"
/// and non-ASCII left as is. The tracking token and the account id are hashed or compared
/// against what the desktop produced, so the bytes have to match.
library;

String jsonQuote(String value) {
  final out = StringBuffer('"');
  for (final unit in value.codeUnits) {
    switch (unit) {
      case 0x22:
        out.write(r'\"');
      case 0x5C:
        out.write(r'\\');
      case 0x08:
        out.write(r'\b');
      case 0x0C:
        out.write(r'\f');
      case 0x0A:
        out.write(r'\n');
      case 0x0D:
        out.write(r'\r');
      case 0x09:
        out.write(r'\t');
      default:
        if (unit < 0x20) {
          out.write('\\u${unit.toRadixString(16).padLeft(4, '0')}');
        } else {
          out.writeCharCode(unit);
        }
    }
  }
  out.write('"');
  return out.toString();
}

String jsonStringify(Object? value) {
  if (value == null) return 'null';
  if (value is String) return jsonQuote(value);
  if (value is bool || value is int) return value.toString();
  if (value is double) {
    return value % 1 == 0 && value.abs() < 1e15 ? value.toInt().toString() : value.toString();
  }
  if (value is Map) {
    return '{${value.entries.map((e) => '${jsonQuote(e.key.toString())}:${jsonStringify(e.value)}').join(',')}}';
  }
  if (value is List) return '[${value.map(jsonStringify).join(',')}]';
  throw ArgumentError('Cannot serialize ${value.runtimeType}');
}
