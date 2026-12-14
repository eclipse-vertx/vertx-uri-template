
package formal.scripts;
import formal.reference.SpecReference;
import io.vertx.uritemplate.*;
import java.util.*;

public class ProbeDistinct {
  public static void main(String[] args) {
    String[] ops = {"", "+", "#", ".", "/", ";", "?", "&", "=", ",", "!", "@", "|"};
    String[] bodies = {
      "", "a", "a*", "a:0", "a:1", "a:01", "a:9999", "a:10000", "a:", "a:1*", "a:*",
      "a.", ".a", "a..b", "a.b", "a,", ",a", "a,,b", "a,b",
      "%2F", "%2f", "%61", "%E2%82%AC", "%F0%9F%8C%89", "%ZZ", "%2", "%C3", "%C3%A9",
      "{a}", "a{b}", "a}"
    };
    System.out.println("=== PARSER FALSE POSITIVES ===");
    for (String op : ops) for (String b : bodies) {
      String t = "{" + op + b + "}";
      boolean spec = ok(() -> SpecReference.parse(t, true));
      boolean act = ok(() -> UriTemplate.of(t));
      if (!spec && act) System.out.println("FP: " + t);
      if (spec && !act) System.out.println("FN: " + t);
    }
    System.out.println("=== SEMANTIC CHECKS ===");
    Map<String, Object> env = new LinkedHashMap<>();
    env.put("mapEmp", Map.of("k1", ""));
    env.put("%2F_map", Map.of("k", "v"));
    env.put("%61", "v");
    env.put("%2f", "v");
    env.put("%F0%9F%8C%89", "v");
    env.put("mapRes", Map.of("%20", "%2F"));
    env.put("supp", "\uD83C\uDF09abc");
    env.put("loneHi", "\uD83C");
    env.put("loneHiA", "\uD83Ca");
    env.put("listNull", Arrays.asList("a", null));
    String[] checks = {
      "{;mapEmp*}", "{?mapEmp*}", "{/mapEmp*}", "{mapEmp*}",
      "{?%2F_map}", "{;%2F_map}", "{?%61}", "{?%2f}", "{?%F0%9F%8C%89}",
      "{+mapRes*}", "{#mapRes*}", "{supp:1}", "{supp:2}", "{loneHi}", "{loneHiA}", "{listNull}"
    };
    for (String t : checks) {
      Variables v = Variables.variables();
      env.forEach((k, val) -> {
        if (val instanceof String) v.set(k, (String) val);
        else if (val instanceof List) v.set(k, (List<String>) val);
        else v.set(k, (Map<String, String>) val);
      });
      String exp = eval(() -> SpecReference.expand(SpecReference.parse(t, true), env, true));
      String act = eval(() -> UriTemplate.of(t).expandToString(v));
      if (!exp.equals(act)) System.out.println(t + " => EXP: " + exp + " | ACT: " + act);
    }
  }
  static boolean ok(Runnable r) { try { r.run(); return true; } catch (Throwable e) { return false; } }
  static String eval(java.util.concurrent.Callable<String> c) { try { return c.call(); } catch (Throwable e) { return "ERR:" + e.getClass().getSimpleName(); } }
}
