package formal.scripts;

import io.vertx.uritemplate.UriTemplate;
import io.vertx.uritemplate.Variables;

/**
 * Empirical scaling experiment verifying asymptotic time and allocation behavior
 * of parsePctEncoded (Arrays.copyOf O(k^2) on invalid/long %XX chains) vs normal literals.
 */
public class ComplexityAudit {
  public static void main(String[] args) {
    int[] sizes = {500, 1000, 2000, 4000, 8000};
    System.out.println("=== Complexity Audit: Normal Literal Scaling ===");
    for (int n : sizes) {
      StringBuilder sb = new StringBuilder(n);
      for (int i = 0; i < n; i++) sb.append('a');
      String s = sb.toString();
      // warmup
      for (int w = 0; w < 5; w++) UriTemplate.of(s);
      long t0 = System.nanoTime();
      for (int r = 0; r < 20; r++) UriTemplate.of(s);
      long dt = (System.nanoTime() - t0) / 20;
      System.out.printf("N=%5d chars -> %8.2f us%n", n, dt / 1000.0);
    }

    System.out.println("=== Complexity Audit: Malformed/Invalid UTF-8 %FF Chain in parsePctEncoded ===");
    for (int n : sizes) {
      StringBuilder sb = new StringBuilder(n * 3);
      for (int i = 0; i < n; i++) sb.append("%FF");
      String s = sb.toString();
      // warmup
      UriTemplate.of(s);
      long t0 = System.nanoTime();
      for (int r = 0; r < 5; r++) UriTemplate.of(s);
      long dt = (System.nanoTime() - t0) / 5;
      System.out.printf("K=%5d %%FF triplets (%6d chars) -> %8.2f ms%n", n, s.length(), dt / 1_000_000.0);
    }

    System.out.println("=== Complexity Audit: Expansion Output Scaling ===");
    StringBuilder bigVal = new StringBuilder();
    for (int i = 0; i < 4000; i++) bigVal.append(' '); // expands 1 -> 3 chars (%20)
    UriTemplate t = UriTemplate.of("{a,a,a,a,a}");
    Variables v = Variables.variables().set("a", bigVal.toString());
    long t0 = System.nanoTime();
    String out = t.expandToString(v);
    long dt = System.nanoTime() - t0;
    System.out.printf("5x repeat of 4000-char space -> outLen=%d in %.2f ms%n", out.length(), dt / 1_000_000.0);
  }
}
