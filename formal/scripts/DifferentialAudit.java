package formal.scripts;

import formal.reference.SpecReference;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.uritemplate.ExpandOptions;
import io.vertx.uritemplate.UriTemplate;
import io.vertx.uritemplate.Variables;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/**
 * Exhaustive bounded enumeration + 1.2M+ differential grammar-guided & adversarial fuzzing
 * comparing io.vertx.uritemplate against independent RFC 6570 SpecReference.
 */
public class DifferentialAudit {

  static class Counterexample {
    String category;
    String template;
    String varsDesc;
    boolean allowMiss;
    String expected;
    String actual;

    Counterexample(String category, String template, String varsDesc, boolean allowMiss, String expected, String actual) {
      this.category = category;
      this.template = template;
      this.varsDesc = varsDesc;
      this.allowMiss = allowMiss;
      this.expected = expected;
      this.actual = actual;
    }
  }

  private static final Map<String, Counterexample> firstByCategory = new LinkedHashMap<>();
  private static final Map<String, Integer> countByCategory = new LinkedHashMap<>();

  private static void record(String category, String template, String varsDesc, boolean allowMiss, String expected, String actual) {
    countByCategory.merge(category, 1, Integer::sum);
    Counterexample existing = firstByCategory.get(category);
    if (existing == null || template.length() < existing.template.length()) {
      firstByCategory.put(category, new Counterexample(category, template, varsDesc, allowMiss, expected, actual));
    }
  }

  private static String safeRunActualParse(String t) {
    try {
      UriTemplate.of(t);
      return "OK";
    } catch (Throwable e) {
      return "ERR:" + e.getClass().getSimpleName() + ":" + e.getMessage();
    }
  }

  private static String safeRunSpecParse(String t, boolean erratum6937) {
    try {
      SpecReference.parse(t, erratum6937);
      return "OK";
    } catch (Throwable e) {
      return "ERR:" + e.getClass().getSimpleName();
    }
  }

  public static void main(String[] args) throws Exception {
    long totalCases = 0;

    // 1. Exhaustive bounded enumeration over representative alphabet for lengths 0..3
    char[] alpha = {
      'a', '{', '}', '+', '#', '.', '/', ';', '?', '&',
      '=', ',', ':', '*', '0', '1', '%', 'F', '\'', ' ',
      '\u20AC', '\uD83C', '\uDF09'
    };
    // Lengths 0, 1, 2, 3: 1 + 23 + 529 + 12167 = 12,720 strings
    totalCases += enumerateTemplates(alpha, 3);

    // 2. Exhaustive 2-char and 3-char inside "{...}" with valid prefixes
    String[] ops = {"", "+", "#", ".", "/", ";", "?", "&", "=", ",", "!", "@", "|"};
    String[] bodies = {
      "", "a", "a*", "a:0", "a:1", "a:01", "a:9999", "a:10000", "a:", "a:1*", "a:*",
      "a.", ".a", "a..b", "a.b", "a,", ",a", "a,,b", "a,b",
      "%2F", "%2f", "%61", "%E2%82%AC", "%F0%9F%8C%89", "%ZZ", "%2", "%C3", "%C3%A9",
      "{a}", "a{b}", "a}"
    };
    for (String op : ops) {
      for (String body : bodies) {
        String t = "{" + op + body + "}";
        checkParse(t, "EXHAUSTIVE_EXPR");
        totalCases++;
      }
    }

    // 3. Single BMP/Supplementary code point literals scan across all 65536 chars + sample supplementary
    for (int cp = 0; cp <= 0xFFFF; cp++) {
      String t = String.valueOf((char) cp);
      checkParse(t, "ALL_BMP_LITERALS");
      totalCases++;
    }
    int[] suppSamples = {0x10000, 0x1F309, 0x1FFFD, 0x1FFFE, 0x1FFFF, 0xE0000, 0xE0100, 0xE1000, 0xEFFFD, 0xF0000, 0xFFFFD, 0xFFFFE, 0x100000, 0x10FFFD, 0x10FFFE};
    for (int cp : suppSamples) {
      String t = new String(Character.toChars(cp));
      checkParse(t, "SUPP_LITERALS");
      totalCases++;
    }

    // 4. Targeted semantic differential probes across all 8 operators
    totalCases += runSemanticMatrix();

    // 5. 1,200,000 random & grammar-guided tests with fixed seed
    Random rng = new Random(20261214L);
    for (int i = 0; i < 1_200_000; i++) {
      boolean validMode = (i % 3 != 0);
      String t = validMode ? genValidTemplate(rng) : genMutatedTemplate(rng);
      Map<String, Object> env = genEnv(rng);
      boolean allowMiss = (i % 5 != 0);
      checkExpand(t, env, allowMiss, "FUZZ");
      totalCases++;
    }

    // Print and save summary
    Files.createDirectories(Paths.get("formal/counterexamples"));
    try (PrintWriter pw = new PrintWriter(new FileWriter("formal/counterexamples/differential-audit-summary.txt"))) {
      pw.println("Total test cases executed: " + totalCases);
      pw.println("Distinct counterexample categories: " + firstByCategory.size());
      pw.println();
      for (Map.Entry<String, Counterexample> e : firstByCategory.entrySet()) {
        Counterexample cx = e.getValue();
        pw.println("=== CATEGORY: " + e.getKey() + " (count=" + countByCategory.get(e.getKey()) + ") ===");
        pw.println("  Template   : " + escape(cx.template));
        pw.println("  AllowMiss  : " + cx.allowMiss);
        pw.println("  Vars       : " + cx.varsDesc);
        pw.println("  Expected   : " + escape(cx.expected));
        pw.println("  Actual     : " + escape(cx.actual));
        pw.println();
      }
    }
    System.out.println("Total test cases executed: " + totalCases);
    System.out.println("Distinct counterexample categories: " + firstByCategory.size());
    for (Map.Entry<String, Counterexample> e : firstByCategory.entrySet()) {
      Counterexample cx = e.getValue();
      System.out.println("[" + e.getKey() + "] count=" + countByCategory.get(e.getKey())
        + " | tmpl=" + escape(cx.template)
        + " | exp=" + escape(cx.expected)
        + " | act=" + escape(cx.actual));
    }
  }

  private static long enumerateTemplates(char[] alpha, int maxLen) {
    long count = 0;
    checkParse("", "ENUM");
    count++;
    StringBuilder sb = new StringBuilder();
    for (int len = 1; len <= maxLen; len++) {
      count += enumerateRec(alpha, len, 0, sb);
    }
    return count;
  }

  private static long enumerateRec(char[] alpha, int targetLen, int depth, StringBuilder sb) {
    if (depth == targetLen) {
      checkParse(sb.toString(), "ENUM");
      return 1;
    }
    long c = 0;
    for (char ch : alpha) {
      sb.append(ch);
      c += enumerateRec(alpha, targetLen, depth + 1, sb);
      sb.setLength(depth);
    }
    return c;
  }

  private static void checkParse(String t, String origin) {
    String specRes = safeRunSpecParse(t, true);
    String specNoErr = safeRunSpecParse(t, false);
    String actRes = safeRunActualParse(t);
    boolean specOk = specRes.equals("OK");
    boolean specNoErrOk = specNoErr.equals("OK");
    boolean actOk = actRes.equals("OK");

    if (specOk && !actOk) {
      if (!specNoErrOk && t.indexOf('\'') >= 0) {
        record("PARSE_ERRATUM_6937_SINGLE_QUOTE_REJECTED", t, "{}", true, "OK (RFC 6570 Erratum 6937)", actRes);
      } else if (t.chars().anyMatch(c -> c >= 0xA0 && !Character.isSurrogate((char) c))) {
        record("PARSE_BMP_UCSCHAR_IPRIVATE_REJECTED", t, "{}", true, "OK (RFC 6570 §2.1 ucschar/iprivate)", actRes);
      } else {
        record("PARSE_FALSE_NEGATIVE_" + origin, t, "{}", true, "OK", actRes);
      }
    } else if (!specOk && actOk) {
      // Check if it crashes on expand!
      String expandOutcome;
      try {
        expandOutcome = "EXPAND:" + UriTemplate.of(t).expandToString(Variables.variables());
      } catch (Throwable ex) {
        expandOutcome = "EXPAND_ERR:" + ex.getClass().getSimpleName();
      }
      record("PARSE_FALSE_POSITIVE_" + origin, t, "{}", true, specRes, "OK -> " + expandOutcome);
    }
  }

  private static void checkExpand(String t, Map<String, Object> env, boolean allowMiss, String origin) {
    SpecReference.ParsedTemplate parsedSpec = null;
    boolean specParseOk = true;
    try {
      parsedSpec = SpecReference.parse(t, true);
    } catch (Throwable e) {
      specParseOk = false;
    }
    UriTemplate actualTmpl = null;
    Throwable actualParseErr = null;
    try {
      actualTmpl = UriTemplate.of(t);
    } catch (Throwable e) {
      actualParseErr = e;
    }

    if (specParseOk && actualParseErr != null) {
      if (t.indexOf('\'') >= 0 && safeRunSpecParse(t, false).startsWith("ERR")) {
        record("PARSE_ERRATUM_6937_SINGLE_QUOTE_REJECTED", t, "{}", allowMiss, "OK", actualParseErr.getClass().getSimpleName());
      } else if (t.chars().anyMatch(c -> c >= 0xA0 && !Character.isSurrogate((char) c))) {
        record("PARSE_BMP_UCSCHAR_IPRIVATE_REJECTED", t, "{}", allowMiss, "OK", actualParseErr.getClass().getSimpleName());
      } else {
        record("PARSE_FALSE_NEGATIVE_" + origin, t, "{}", allowMiss, "OK", actualParseErr.getClass().getSimpleName());
      }
      return;
    }
    if (!specParseOk && actualParseErr == null) {
      record("PARSE_FALSE_POSITIVE_" + origin, t, "{}", allowMiss, "IllegalArgumentException", "Accepted");
      return;
    }
    if (!specParseOk) {
      return;
    }

    // Both parsed OK. Now expand!
    Variables vars = toVariables(env);
    String specOut = null;
    Throwable specErr = null;
    try {
      specOut = SpecReference.expand(parsedSpec, env, allowMiss);
    } catch (Throwable e) {
      specErr = e;
    }
    String actOut = null;
    Throwable actErr = null;
    try {
      actOut = actualTmpl.expandToString(vars, new ExpandOptions().setAllowVariableMiss(allowMiss));
    } catch (Throwable e) {
      actErr = e;
    }

    if (specErr != null || actErr != null) {
      String se = specErr == null ? "OK:" + specOut : "ERR:" + specErr.getClass().getSimpleName();
      String ae = actErr == null ? "OK:" + actOut : "ERR:" + actErr.getClass().getSimpleName();
      if (specErr == null || actErr == null || !specErr.getClass().equals(actErr.getClass())) {
        String cat = "EXPAND_EXCEPTION_MISMATCH";
        if (actErr instanceof StringIndexOutOfBoundsException) cat = "SURROGATE_SIOOBE_CRASH";
        else if (actErr instanceof NullPointerException) cat = "NULL_MEMBER_NPE_CRASH";
        else if (specErr != null && specErr.getMessage() != null && specErr.getMessage().contains("unpaired surrogate")) cat = "UNPAIRED_SURROGATE_HANDLING";
        else if (specErr instanceof NoSuchElementException && actErr == null) cat = "ALLOW_MISS_FALSE_EMPTY_COMPOSITE";
        record(cat, t, descEnv(env), allowMiss, se, ae);
      }
      return;
    }

    if (!Objects.equals(specOut, actOut)) {
      String cat = classifyMismatch(t, env, specOut, actOut);
      record(cat, t, descEnv(env), allowMiss, specOut, actOut);
    }
  }

  private static String classifyMismatch(String t, Map<String, Object> env, String exp, String act) {
    if (t.contains(";") && t.contains("*")) return "SEMI_EXPLODE_EMPTY_OR_MAP_MISMATCH";
    if (t.contains("%")) return "PCT_ENCODED_VARNAME_MISMATCH";
    if (t.contains(":")) return "PREFIX_TRUNCATION_SURROGATE_MISMATCH";
    if (t.contains("+") || t.contains("#")) return "RESERVED_MAP_KEY_MISMATCH";
    return "EXPANSION_VALUE_MISMATCH";
  }

  private static long runSemanticMatrix() {
    long n = 0;
    String[] ops = {"", "+", "#", ".", "/", ";", "?", "&"};
    Map<String, Object> env = new LinkedHashMap<>();
    env.put("s", "abc");
    env.put("emp", "");
    env.put("supp", "\uD83C\uDF09abc");
    env.put("loneHi", "\uD83C");
    env.put("loneHiMid", "\uD83Ca");
    env.put("loneLo", "\uDF09");
    env.put("listEmp", Arrays.asList("a", "", "b"));
    env.put("listNull", Arrays.asList("a", null, "b"));
    env.put("listAllNull", Arrays.asList((String) null));
    env.put("listEmpty", Collections.emptyList());
    Map<String, String> mapEmp = new LinkedHashMap<>();
    mapEmp.put("k1", "");
    mapEmp.put("k2", "v2");
    env.put("mapEmp", mapEmp);
    Map<String, String> mapNull = new LinkedHashMap<>();
    mapNull.put("k1", null);
    mapNull.put("k2", "v2");
    env.put("mapNull", mapNull);
    Map<String, String> mapAllNull = new LinkedHashMap<>();
    mapAllNull.put("k1", null);
    env.put("mapAllNull", mapAllNull);
    Map<String, String> mapRes = new LinkedHashMap<>();
    mapRes.put("a/b", "c/d");
    mapRes.put("%20", "%2F");
    env.put("mapRes", mapRes);
    env.put("mapEmpty", Collections.emptyMap());
    env.put("%61", "fromPct61");
    env.put("a", "fromA");
    env.put("%2f", "lowerHex");
    env.put("%F0%9F%8C%89", "suppName");
    env.put("%2F_map", Collections.singletonMap("k", "v"));
    env.put("%C3", "invalidUtf8Name");

    String[] varnames = {
      "s", "emp", "supp", "loneHi", "loneHiMid", "loneLo",
      "listEmp", "listNull", "listAllNull", "listEmpty",
      "mapEmp", "mapNull", "mapAllNull", "mapRes", "mapEmpty",
      "%61", "a", "%2f", "%F0%9F%8C%89", "%2F_map", "%C3", "missing"
    };
    String[] mods = {"", "*", ":1", ":2", ":3"};

    for (String op : ops) {
      for (String vn : varnames) {
        for (String mod : mods) {
          String t = "{" + op + vn + mod + "}";
          for (boolean am : new boolean[]{true, false}) {
            checkExpand(t, env, am, "MATRIX");
            n++;
          }
        }
      }
    }
    return n;
  }

  private static String genValidTemplate(Random rng) {
    StringBuilder sb = new StringBuilder();
    int terms = rng.nextInt(5);
    String[] ops = {"", "+", "#", ".", "/", ";", "?", "&"};
    String[] vnames = {"a", "b", "x.y", "u_1", "%2F", "%2f", "%61", "%E2%82%AC", "%F0%9F%8C%89", "list", "map"};
    String[] lits = {"foo", "/", "'", "\u20AC", "\uD83C\uDF09", "%20", "a/b?c=1", "~-._"};
    for (int i = 0; i < terms; i++) {
      if (rng.nextBoolean()) {
        sb.append(lits[rng.nextInt(lits.length)]);
      } else {
        sb.append('{').append(ops[rng.nextInt(ops.length)]);
        int vc = 1 + rng.nextInt(3);
        for (int v = 0; v < vc; v++) {
          if (v > 0) sb.append(',');
          sb.append(vnames[rng.nextInt(vnames.length)]);
          int m = rng.nextInt(5);
          if (m == 1) sb.append('*');
          else if (m == 2) sb.append(':').append(1 + rng.nextInt(9999));
        }
        sb.append('}');
      }
    }
    return sb.toString();
  }

  private static String genMutatedTemplate(Random rng) {
    String base = genValidTemplate(rng);
    int op = rng.nextInt(6);
    if (op == 0) return base + "{";
    if (op == 1) return base + "}";
    if (op == 2) return "{}" + base;
    if (op == 3) return "{=a}" + base;
    if (op == 4) return "{a:0}" + base;
    return "{a..b}" + base;
  }

  private static Map<String, Object> genEnv(Random rng) {
    Map<String, Object> env = new LinkedHashMap<>();
    String[] vals = {"", "val", "a/b?c=1", "50%", "%2F", "\u20AC", "\uD83C\uDF09xy", "\uD83Ca", "\uD83C"};
    String[] keys = {"a", "b", "x.y", "u_1", "%2F", "%2f", "%61", "%E2%82%AC", "%F0%9F%8C%89"};
    for (String k : keys) {
      int r = rng.nextInt(4);
      if (r == 1) env.put(k, vals[rng.nextInt(vals.length)]);
      else if (r == 2) env.put(k, vals[rng.nextInt(vals.length)]);
    }
    int lr = rng.nextInt(4);
    if (lr == 1) env.put("list", Arrays.asList("one", "", "two/3"));
    else if (lr == 2) env.put("list", Collections.emptyList());
    else if (lr == 3) env.put("list", Arrays.asList("one", null, "two"));

    int mr = rng.nextInt(4);
    if (mr == 1) {
      Map<String, String> m = new LinkedHashMap<>();
      m.put("k1", "v1");
      m.put("k/2", "");
      env.put("map", m);
    } else if (mr == 2) {
      env.put("map", Collections.emptyMap());
    } else if (mr == 3) {
      Map<String, String> m = new LinkedHashMap<>();
      m.put("k1", "v1");
      m.put("k2", null);
      env.put("map", m);
    }
    return env;
  }

  private static Variables toVariables(Map<String, Object> env) {
    Variables v = Variables.variables();
    for (Map.Entry<String, Object> e : env.entrySet()) {
      if (e.getValue() instanceof String) v.set(e.getKey(), (String) e.getValue());
      else if (e.getValue() instanceof List) v.set(e.getKey(), (List<String>) e.getValue());
      else if (e.getValue() instanceof Map) v.set(e.getKey(), (Map<String, String>) e.getValue());
    }
    return v;
  }

  private static String descEnv(Map<String, Object> env) {
    StringBuilder sb = new StringBuilder("{");
    boolean first = true;
    for (Map.Entry<String, Object> e : env.entrySet()) {
      if (!first) sb.append(", ");
      first = false;
      sb.append(escape(e.getKey())).append("=").append(escape(String.valueOf(e.getValue())));
    }
    return sb.append("}").toString();
  }

  private static String escape(String s) {
    if (s == null) return "null";
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c >= 0x20 && c < 0x7F) sb.append(c);
      else sb.append(String.format("\\u%04X", (int) c));
    }
    return sb.toString();
  }
}
