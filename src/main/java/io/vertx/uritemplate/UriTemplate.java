/*
 * Copyright (c) 2011-2022 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License 2.0 which is available at
 * http://www.eclipse.org/legal/epl-2.0, or the Apache License, Version 2.0
 * which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package io.vertx.uritemplate;

import io.vertx.codegen.annotations.VertxGen;
import io.vertx.uritemplate.impl.UriTemplateImpl;

import java.util.Map;

/**
 * A URI template that follows the <a href="https://datatracker.ietf.org/doc/html/rfc6570">rfc6570</a> level 4.
 *
 * <p> A template is immutable and thread safe, it can be safely shared between threads after its creation.
 * If you are sharing a template as a static variables, keep in mind that {@link #of(String)} can fail and create
 * a classloading issue.
 *
 * <p> Matching is limited to simple string expansion, reserved expansion and fragment expansion expressions
 * containing a single variable without a value modifier. Other expressions are not supported by
 * {@link #matches(String)} and {@link #match(String)}.
 *
 * @author <a href="mailto:julien@julienviet.com">Julien Viet</a>
 */
@VertxGen
public interface UriTemplate {

  /**
   * Create a template from a string {@code uri}.
   *
   * <p> The string {@code uri} is validated and parsed, invalid inputs are rejected with a {@link IllegalArgumentException}.
   *
   * @param uri the template string
   * @return the template
   * @throws IllegalArgumentException when the template
   */
  static UriTemplate of(String uri) {
    return new UriTemplateImpl.Parser().parseURITemplate(uri);
  }

  /**
   * Expand this template to a string.
   *
   * @param variables the variables
   * @return the string expansion of this template with the {@code variables}
   */
  String expandToString(Variables variables);

  /**
   * Expand this template to a string.
   *
   * @param variables the variables
   * @param options the options to control template expansion
   * @return the string expansion of this template with the {@code variables}
   */
  String expandToString(Variables variables, ExpandOptions options);

  /**
   * Indicate whether the given {@code uri} matches this template.
   *
   * <p> Matching supports simple string expansion ({@code {var}}), reserved expansion ({@code {+var}})
   * and fragment expansion ({@code {#var}}) expressions containing a single variable without a value modifier.
   *
   * @param uri the URI to match, or {@code null} to return {@code false}
   * @return {@code true} if the given {@code uri} matches this template, {@code false} otherwise
   * @throws UnsupportedOperationException when this template contains an expression that is not supported for matching
   */
  boolean matches(String uri);

  /**
   * Match the given {@code uri} against this template and extract the matched variable values.
   *
   * <p> Matching supports simple string expansion ({@code {var}}), reserved expansion ({@code {+var}})
   * and fragment expansion ({@code {#var}}) expressions containing a single variable without a value modifier.
   * The returned values are percent-decoded. When a variable occurs more than once, all occurrences must decode
   * to the same value. The returned map is unmodifiable.
   *
   * @param uri the URI to match, or {@code null} to return an empty map
   * @return a map of variable names to their matched values, or an empty map if the URI does not match
   * @throws UnsupportedOperationException when this template contains an expression that is not supported for matching
   */
  Map<String, String> match(String uri);

}
