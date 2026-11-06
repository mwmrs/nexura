package de.mwmrs.nexura.plugin.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a plugin endpoint that receives a plain HTML form ({@code application/x-www-form-urlencoded})
 * from a page of the site. The application then checks the form field {@value #FIELD} against the
 * session (see {@link FormSecurity#csrfToken()}) instead of the {@code X-CSRF-Token} header;
 * another content type or a missing or wrong token is answered with 403. The method must take
 * {@code @FormParam} parameters. Origin check and authentication apply unchanged.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface FormPost {

    String FIELD = "csrf";
}
