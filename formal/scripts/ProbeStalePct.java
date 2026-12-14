
package formal.scripts;
import io.vertx.uritemplate.*;
public class ProbeStalePct {
  public static void main(String[] args) {
    Variables v = Variables.variables()
      .set("%E2%82%AC", "euro")
      .set("%F0%9F%8C%89", "bridge")
      .set("%C3%20", "bad");
    System.out.println("{?%E2%82%AC,%F0%9F%8C%89} => " + UriTemplate.of("{?%E2%82%AC,%F0%9F%8C%89}").expandToString(v));
    System.out.println("{?%E2%82%AC,%C3%20} => " + UriTemplate.of("{?%E2%82%AC,%C3%20}").expandToString(v));
  }
}
