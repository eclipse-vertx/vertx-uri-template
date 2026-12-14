package formal.modelchecking;

import io.vertx.uritemplate.ExpandOptions;
import io.vertx.uritemplate.impl.UriTemplateImpl;
import org.cprover.CProver;

/**
 * JBMC Bounded Model Checking harnesses exercising the ACTUAL compiled bytecode
 * of io.vertx.uritemplate in target/classes (methods avoiding CharObjectHashMap clinit).
 */
public class JbmcHarness {

  public static void checkExpandOptions(boolean miss) {
    ExpandOptions opts = new ExpandOptions().setAllowVariableMiss(miss);
    assert opts.getAllowVariableMiss() == miss;
    ExpandOptions copy = new ExpandOptions(opts);
    assert copy.getAllowVariableMiss() == miss;
  }

  public static void checkParseMaxLengthSymbolic(String s) {
    CProver.assume(s != null && s.length() <= 6);
    UriTemplateImpl.Parser p = new UriTemplateImpl.Parser();
    int res = p.parseMaxLength(s, 0);
    assert res >= 0 && res <= s.length();
  }

  public static void checkParseModifierSymbolic(String s) {
    CProver.assume(s != null && s.length() <= 6);
    UriTemplateImpl.Parser p = new UriTemplateImpl.Parser();
    int res = p.parseModifierLevel4(s, 0);
    assert res >= 0 && res <= s.length();
  }

  public static void checkParseDigitSymbolic(String s, int pos) {
    CProver.assume(s != null && s.length() <= 4 && pos >= 0 && pos <= s.length());
    UriTemplateImpl.Parser p = new UriTemplateImpl.Parser();
    int res = p.parseDIGIT(s, pos);
    assert res == pos || res == pos + 1;
    assert res <= s.length();
  }

  // Adversarial check on Parser.parseVariableList("") (triggers empty varspec -> null added)
  public static void checkVariableListNonEmpty() {
    UriTemplateImpl.Parser p = new UriTemplateImpl.Parser();
    int res = p.parseVariableList("", 0);
    // In RFC 6570 §2.3 variable-list MUST have >= 1 varspec; parser sets varspec = null!
    assert res == 0 && p.varspec == null;
  }
}
