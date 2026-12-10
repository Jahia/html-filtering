package org.jahia.modules.htmlfiltering.model.validation.constraints;

import org.jahia.modules.htmlfiltering.model.validation.ValidAttributeNamesValidator;

import javax.validation.Constraint;
import javax.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidAttributeNamesValidator.class)
public @interface ValidAttributeNames {
    String message() default "Attributes must be names, or prefixes that end in '-*'";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
