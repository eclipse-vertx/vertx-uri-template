package formal.reference;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Independent mathematical reference implementation derived directly from:
 * - RFC 6570 (URI Template, March 2012)
 * - RFC 6570 Verified Erratum 6937 (literals includes %x27 single quote)
 * - RFC 3986 / RFC 3987 / RFC 3629
 * - Vert.x allowVariableMiss extension
 *
 * Completely independent of io.vertx.uritemplate.impl.UriTemplateImpl.
 */
public final class SpecReference {

  public enum Op {
    NUL('\0', "", ",", false, "", false),
    PLUS('+', "", ",", false, "", true),
    HASH('#', "#", ",", false, "", true),
    DOT('.', ".", ".", false, "", false),
    SLASH('/', "/", "/", false, "", false),
    SEMI(';', ";", ";", true, "", false),
    QUERY('?', "?", "&", true, "=", false),
    AMP('&', "&", "&", true, "=", false);

    public final char ch;
    public final String first;
    public final String sep;
    public final boolean named;
    public final String ifemp;
    public final boolean allowReserved;

    Op(char ch, String first, String sep, boolean named, String ifemp, boolean allowReserved) {
      this.ch = ch;
      this.first = first;
      this.sep = sep;
      this.named = named;
      this.ifemp = ifemp;
      this.allowReserved = allowReserved;
    }

    public static Op fromChar(char c) {
      for (Op op : values()) {
        if (op.ch != '\0' && op.ch == c) {
          return op;
        }
      }
      return null;
    }
  }

  public static final class Varspec {
    public final String varname;
    public final int maxLength; // -1 if absent
    public final boolean explode;

    public Varspec(String varname, int maxLength, boolean explode) {
      this.varname = varname;
      this.maxLength = maxLength;
      this.explode = explode;
    }
  }

  public interface Term {}

  public static final class LiteralTerm implements Term {
    public final String expandedLiteral;

    public LiteralTerm(String expandedLiteral) {
      this.expandedLiteral = expandedLiteral;
    }
  }

  public static final class ExprTerm implements Term {
    public final Op op;
    public final List<Varspec> varspecs;

    public ExprTerm(Op op, List<Varspec> varspecs) {
      this.op = op;
      this.varspecs = Collections.unmodifiableList(new ArrayList<>(varspecs));
    }
  }

  public static final class ParsedTemplate {
    public final List<Term> terms;

    public ParsedTemplate(List<Term> terms) {
      this.terms = Collections.unmodifiableList(new ArrayList<>(terms));
    }
  }

  private SpecReference() {}

  // RFC 6570 §1.5
  public static boolean isAlpha(int cp) {
    return ('A' <= cp && cp <= 'Z') || ('a' <= cp && cp <= 'z');
  }

  public static boolean isDigit(int cp) {
    return '0' <= cp && cp <= '9';
  }

  public static boolean isHexDig(int cp) {
    return isDigit(cp) || ('A' <= cp && cp <= 'F') || ('a' <= cp && cp <= 'f');
  }

  public static boolean isUnreserved(int cp) {
    return isAlpha(cp) || isDigit(cp) || cp == '-' || cp == '.' || cp == '_' || cp == '~';
  }

  public static boolean isGenDelims(int cp) {
    return cp == ':' || cp == '/' || cp == '?' || cp == '#' || cp == '[' || cp == ']' || cp == '@';
  }

  public static boolean isSubDelims(int cp) {
    return cp == '!' || cp == '$' || cp == '&' || cp == '\'' || cp == '(' || cp == ')'
      || cp == '*' || cp == '+' || cp == ',' || cp == ';' || cp == '=';
  }

  public static boolean isReserved(int cp) {
    return isGenDelims(cp) || isSubDelims(cp);
  }

  public static boolean isUcschar(int cp) {
    return (0xA0 <= cp && cp <= 0xD7FF)
      || (0xF900 <= cp && cp <= 0xFDCF)
      || (0xFDF0 <= cp && cp <= 0xFFEF)
      || (0x10000 <= cp && cp <= 0x1FFFD)
      || (0x20000 <= cp && cp <= 0x2FFFD)
      || (0x30000 <= cp && cp <= 0x3FFFD)
      || (0x40000 <= cp && cp <= 0x4FFFD)
      || (0x50000 <= cp && cp <= 0x5FFFD)
      || (0x60000 <= cp && cp <= 0x6FFFD)
      || (0x70000 <= cp && cp <= 0x7FFFD)
      || (0x80000 <= cp && cp <= 0x8FFFD)
      || (0x90000 <= cp && cp <= 0x9FFFD)
      || (0xA0000 <= cp && cp <= 0xAFFFD)
      || (0xB0000 <= cp && cp <= 0xBFFFD)
      || (0xC0000 <= cp && cp <= 0xCFFFD)
      || (0xD0000 <= cp && cp <= 0xDFFFD)
      || (0xE1000 <= cp && cp <= 0xEFFFD);
  }

  public static boolean isIprivate(int cp) {
    return (0xE000 <= cp && cp <= 0xF8FF)
      || (0xF0000 <= cp && cp <= 0xFFFFD)
      || (0x100000 <= cp && cp <= 0x10FFFD);
  }

  public static boolean isOpReserve(char c) {
    return c == '=' || c == ',' || c == '!' || c == '@' || c == '|';
  }

  /**
   * RFC 6570 §2.1 literals (non-pct-encoded code point).
   * @param includeErratum6937 whether single quote 0x27 is permitted per Verified Erratum 6937
   */
  public static boolean isLiteralCodePoint(int cp, boolean includeErratum6937) {
    if (cp == 0x21 || (0x23 <= cp && cp <= 0x24) || cp == 0x26) return true;
    if (includeErratum6937 && cp == 0x27) return true;
    if ((0x28 <= cp && cp <= 0x3B) || cp == 0x3D || (0x3F <= cp && cp <= 0x5B)
      || cp == 0x5D || cp == 0x5F || (0x61 <= cp && cp <= 0x7A) || cp == 0x7E) {
      return true;
    }
    return isUcschar(cp) || isIprivate(cp);
  }

  private static boolean isPctEncodedAt(String s, int i) {
    return i + 2 < s.length()
      && s.charAt(i) == '%'
      && isHexDig(s.charAt(i + 1))
      && isHexDig(s.charAt(i + 2));
  }

  private static void pctEncodeCodePoint(int cp, StringBuilder out) {
    String str = new String(Character.toChars(cp));
    byte[] bytes = str.getBytes(StandardCharsets.UTF_8);
    for (byte b : bytes) {
      out.append('%');
      out.append(Character.toUpperCase(Character.forDigit((b >> 4) & 0xF, 16)));
      out.append(Character.toUpperCase(Character.forDigit(b & 0xF, 16)));
    }
  }

  /**
   * Independent RFC 6570 Level 4 parser.
   * Rejects unpaired surrogates in templates, reserved future operators, empty expressions, etc.
   */
  public static ParsedTemplate parse(String template, boolean includeErratum6937) {
    if (template == null) {
      throw new IllegalArgumentException("null template");
    }
    List<Term> terms = new ArrayList<>();
    int n = template.length();
    int i = 0;
    while (i < n) {
      if (template.charAt(i) == '{') {
        int close = template.indexOf('}', i + 1);
        if (close < 0) {
          throw new IllegalArgumentException("Unclosed expression at " + i);
        }
        String body = template.substring(i + 1, close);
        if (body.isEmpty()) {
          throw new IllegalArgumentException("Empty expression at " + i);
        }
        int p = 0;
        char first = body.charAt(0);
        if (isOpReserve(first)) {
          throw new IllegalArgumentException("Reserved operator: " + first);
        }
        Op op = Op.fromChar(first);
        if (op != null) {
          p = 1;
        } else {
          op = Op.NUL;
        }
        if (p >= body.length()) {
          throw new IllegalArgumentException("Missing variable-list at " + i);
        }
        String varListStr = body.substring(p);
        String[] rawSpecs = varListStr.split(",", -1);
        List<Varspec> specs = new ArrayList<>(rawSpecs.length);
        for (String rawSpec : rawSpecs) {
          specs.add(parseVarspec(rawSpec));
        }
        terms.add(new ExprTerm(op, specs));
        i = close + 1;
      } else {
        StringBuilder lit = new StringBuilder();
        while (i < n && template.charAt(i) != '{') {
          char c = template.charAt(i);
          if (Character.isSurrogate(c)) {
            if (!Character.isHighSurrogate(c) || i + 1 >= n || !Character.isLowSurrogate(template.charAt(i + 1))) {
              throw new IllegalArgumentException("Invalid UTF-16 surrogate in template at " + i);
            }
            int cp = Character.codePointAt(template, i);
            if (!isLiteralCodePoint(cp, includeErratum6937)) {
              throw new IllegalArgumentException("Invalid literal code point U+" + Integer.toHexString(cp));
            }
            pctEncodeCodePoint(cp, lit);
            i += 2;
          } else if (c == '%') {
            if (!isPctEncodedAt(template, i)) {
              throw new IllegalArgumentException("Invalid percent encoding at " + i);
            }
            lit.append(template, i, i + 3);
            i += 3;
          } else {
            if (!isLiteralCodePoint(c, includeErratum6937)) {
              throw new IllegalArgumentException("Invalid literal char: U+" + Integer.toHexString(c));
            }
            if (isUnreserved(c) || isReserved(c)) {
              lit.append(c);
            } else {
              pctEncodeCodePoint(c, lit);
            }
            i += 1;
          }
        }
        terms.add(new LiteralTerm(lit.toString()));
      }
    }
    return new ParsedTemplate(terms);
  }

  private static Varspec parseVarspec(String spec) {
    if (spec.isEmpty()) {
      throw new IllegalArgumentException("Empty varspec");
    }
    int n = spec.length();
    int i = 0;
    // varname = varchar *( ["."] varchar )
    int varEnd = parseVarnameEnd(spec);
    if (varEnd <= 0) {
      throw new IllegalArgumentException("Empty varname in varspec: " + spec);
    }
    String varname = spec.substring(0, varEnd);
    i = varEnd;
    int maxLength = -1;
    boolean explode = false;
    if (i < n) {
      char m = spec.charAt(i);
      if (m == '*') {
        explode = true;
        i++;
      } else if (m == ':') {
        i++;
        if (i >= n) {
          throw new IllegalArgumentException("Incomplete prefix modifier: " + spec);
        }
        char d1 = spec.charAt(i);
        if (d1 < '1' || d1 > '9') {
          throw new IllegalArgumentException("Invalid prefix first digit: " + spec);
        }
        int val = d1 - '0';
        i++;
        int count = 1;
        while (i < n && count < 4 && isDigit(spec.charAt(i))) {
          val = val * 10 + (spec.charAt(i) - '0');
          i++;
          count++;
        }
        maxLength = val;
      } else {
        throw new IllegalArgumentException("Unexpected char in varspec: " + spec);
      }
    }
    if (i != n) {
      throw new IllegalArgumentException("Trailing characters in varspec: " + spec);
    }
    return new Varspec(varname, maxLength, explode);
  }

  private static int parseVarnameEnd(String spec) {
    int n = spec.length();
    int i = 0;
    // Must start with at least one varchar
    int next = consumeVarchar(spec, i);
    if (next == i) return -1;
    i = next;
    while (i < n) {
      char c = spec.charAt(i);
      if (c == ':' || c == '*') {
        break;
      }
      if (c == '.') {
        int afterDot = consumeVarchar(spec, i + 1);
        if (afterDot == i + 1) {
          throw new IllegalArgumentException("Dot not followed by varchar in varname: " + spec);
        }
        i = afterDot;
      } else {
        next = consumeVarchar(spec, i);
        if (next == i) {
          throw new IllegalArgumentException("Invalid char in varname: " + spec);
        }
        i = next;
      }
    }
    return i;
  }

  private static int consumeVarchar(String s, int pos) {
    if (pos >= s.length()) return pos;
    char c = s.charAt(pos);
    if (isAlpha(c) || isDigit(c) || c == '_') {
      return pos + 1;
    }
    if (isPctEncodedAt(s, pos)) {
      return pos + 3;
    }
    return pos;
  }

  public static String encodeValue(String s, boolean allowReserved, int maxCodePoints) {
    if (maxCodePoints > 0) {
      s = prefixByCodePoints(s, maxCodePoints);
    }
    StringBuilder out = new StringBuilder();
    int n = s.length();
    int i = 0;
    while (i < n) {
      char c = s.charAt(i);
      if (Character.isSurrogate(c)) {
        if (!Character.isHighSurrogate(c) || i + 1 >= n || !Character.isLowSurrogate(s.charAt(i + 1))) {
          throw new IllegalArgumentException("Malformed UTF-16 unpaired surrogate in variable value");
        }
        int cp = Character.codePointAt(s, i);
        pctEncodeCodePoint(cp, out);
        i += 2;
      } else if (allowReserved && c == '%' && isPctEncodedAt(s, i)) {
        out.append(s, i, i + 3);
        i += 3;
      } else if (isUnreserved(c) || (allowReserved && isReserved(c))) {
        out.append(c);
        i += 1;
      } else {
        pctEncodeCodePoint(c, out);
        i += 1;
      }
    }
    return out.toString();
  }

  public static String prefixByCodePoints(String s, int maxCodePoints) {
    int count = 0;
    int i = 0;
    int n = s.length();
    while (i < n && count < maxCodePoints) {
      char c = s.charAt(i);
      if (Character.isSurrogate(c)) {
        if (!Character.isHighSurrogate(c) || i + 1 >= n || !Character.isLowSurrogate(s.charAt(i + 1))) {
          throw new IllegalArgumentException("Malformed UTF-16 unpaired surrogate in variable value");
        }
        i += 2;
      } else {
        i += 1;
      }
      count++;
    }
    return s.substring(0, i);
  }

  public static String expand(ParsedTemplate parsed, Map<String, Object> env, boolean allowVariableMiss) {
    StringBuilder out = new StringBuilder();
    for (Term term : parsed.terms) {
      if (term instanceof LiteralTerm) {
        out.append(((LiteralTerm) term).expandedLiteral);
      } else {
        ExprTerm expr = (ExprTerm) term;
        expandExpr(expr, env, allowVariableMiss, out);
      }
    }
    return out.toString();
  }

  @SuppressWarnings("unchecked")
  private static void expandExpr(ExprTerm expr, Map<String, Object> env, boolean allowVariableMiss, StringBuilder out) {
    Op op = expr.op;
    boolean firstWritten = false;
    for (Varspec vs : expr.varspecs) {
      Object val = env == null ? null : env.get(vs.varname);
      if (val == null) {
        if (!allowVariableMiss) {
          throw new NoSuchElementException("Variable " + vs.varname + " is missing");
        }
        continue;
      }
      if (val instanceof String) {
        String s = (String) val;
        if (!firstWritten) {
          out.append(op.first);
          firstWritten = true;
        } else {
          out.append(op.sep);
        }
        if (op.named) {
          out.append(vs.varname); // RFC 6570 §2.3 & §3.2.7-9: varname pct-encoded triplets preserved
          if (s.isEmpty()) {
            out.append(op.ifemp);
            continue;
          }
          out.append('=');
        }
        out.append(encodeValue(s, op.allowReserved, vs.maxLength));
      } else if (val instanceof List) {
        List<String> raw = (List<String>) val;
        List<String> defined = new ArrayList<>();
        for (String item : raw) {
          if (item != null) defined.add(item);
        }
        if (vs.maxLength > 0 && !defined.isEmpty()) {
          throw new IllegalArgumentException("Prefix modifier on list");
        }
        if (defined.isEmpty()) {
          if (!allowVariableMiss) {
            throw new NoSuchElementException("List variable " + vs.varname + " is undefined");
          }
          continue;
        }
        if (vs.maxLength > 0) {
          throw new IllegalArgumentException("Prefix modifier on list");
        }
        if (!firstWritten) {
          out.append(op.first);
          firstWritten = true;
        } else {
          out.append(op.sep);
        }
        if (!vs.explode) {
          if (op.named) {
            out.append(vs.varname);
            out.append('=');
          }
          for (int k = 0; k < defined.size(); k++) {
            if (k > 0) out.append(',');
            out.append(encodeValue(defined.get(k), op.allowReserved, -1));
          }
        } else {
          for (int k = 0; k < defined.size(); k++) {
            if (k > 0) out.append(op.sep);
            String item = defined.get(k);
            if (op.named) {
              out.append(vs.varname);
              if (item.isEmpty()) {
                out.append(op.ifemp);
              } else {
                out.append('=').append(encodeValue(item, op.allowReserved, -1));
              }
            } else {
              out.append(encodeValue(item, op.allowReserved, -1));
            }
          }
        }
      } else if (val instanceof Map) {
        Map<String, String> raw = (Map<String, String>) val;
        List<Map.Entry<String, String>> defined = new ArrayList<>();
        for (Map.Entry<String, String> e : raw.entrySet()) {
          if (e.getValue() != null) defined.add(e);
        }
        if (vs.maxLength > 0) {
          throw new IllegalArgumentException("Prefix modifier on map");
        }
        if (defined.isEmpty()) {
          if (!allowVariableMiss) {
            throw new NoSuchElementException("Map variable " + vs.varname + " is undefined");
          }
          continue;
        }
        if (!firstWritten) {
          out.append(op.first);
          firstWritten = true;
        } else {
          out.append(op.sep);
        }
        if (!vs.explode) {
          if (op.named) {
            out.append(vs.varname);
            out.append('=');
          }
          for (int k = 0; k < defined.size(); k++) {
            if (k > 0) out.append(',');
            Map.Entry<String, String> e = defined.get(k);
            out.append(encodeValue(e.getKey(), op.allowReserved, -1));
            out.append(',');
            out.append(encodeValue(e.getValue(), op.allowReserved, -1));
          }
        } else {
          for (int k = 0; k < defined.size(); k++) {
            if (k > 0) out.append(op.sep);
            Map.Entry<String, String> e = defined.get(k);
            out.append(encodeValue(e.getKey(), op.allowReserved, -1));
            if (op.named && e.getValue().isEmpty()) {
              out.append(op.ifemp);
            } else {
              out.append('=').append(encodeValue(e.getValue(), op.allowReserved, -1));
            }
          }
        }
      } else {
        throw new UnsupportedOperationException("Unsupported variable type: " + val.getClass());
      }
    }
  }
}
