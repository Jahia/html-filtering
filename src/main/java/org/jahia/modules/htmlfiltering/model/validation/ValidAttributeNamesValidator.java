package org.jahia.modules.htmlfiltering.model.validation;

import org.apache.commons.lang3.StringUtils;
import org.jahia.modules.htmlfiltering.model.ConfigModel;
import org.jahia.modules.htmlfiltering.model.ElementModel;
import org.jahia.modules.htmlfiltering.model.PolicyModel;
import org.jahia.modules.htmlfiltering.model.RuleSetModel;
import org.jahia.modules.htmlfiltering.model.validation.constraints.ValidAttributeNames;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Checks the attribute names of the rules: a name, or a prefix that ends in {@code -*}, such as {@code data-*}. A prefix
 * starts with a letter and holds up to 127 letters, digits, {@code -} and {@code _}, so a name longer than it fits the
 * 128 characters of an HTML name.
 * An allowed rule cannot name a {@code data-hx-*} attribute, because html-filtering always removes them.
 */
public class ValidAttributeNamesValidator implements ConstraintValidator<ValidAttributeNames, ConfigModel> {
    private static final Pattern NAME_OR_PREFIX = Pattern.compile("[^*]+|[A-Za-z][A-Za-z0-9_-]{0,125}-\\*");
    private static final String HTMX_ALIAS_PREFIX = "data-hx-";

    @Override
    public void initialize(ValidAttributeNames constraintAnnotation) {
        // Do nothing
    }

    @Override
    public boolean isValid(ConfigModel configModel, ConstraintValidatorContext context) {
        if (configModel == null) {
            return true;
        }

        boolean isValid = validatePolicyModel(configModel.getEditWorkspace(), context, "editWorkspace");
        isValid &= validatePolicyModel(configModel.getLiveWorkspace(), context, "liveWorkspace");
        return isValid;
    }

    private boolean validatePolicyModel(PolicyModel model, ConstraintValidatorContext context, String path) {
        if (model == null) {
            return true;
        }

        boolean isValid = validateRuleSet(model.getAllowedRuleSet(), true, context, path + ".allowedRuleSet");
        isValid &= validateRuleSet(model.getDisallowedRuleSet(), false, context, path + ".disallowedRuleSet");
        return isValid;
    }

    private boolean validateRuleSet(RuleSetModel ruleSet, boolean allowed, ConstraintValidatorContext context, String path) {
        if (ruleSet == null || ruleSet.getElements() == null) {
            return true;
        }

        boolean isValid = true;
        for (int i = 0; i < ruleSet.getElements().size(); i++) {
            ElementModel element = ruleSet.getElements().get(i);
            if (element == null || element.getAttributes() == null) {
                continue;
            }
            for (String attribute : element.getAttributes()) {
                String message = violationOf(attribute, allowed);
                if (message != null) {
                    context.disableDefaultConstraintViolation();
                    context.buildConstraintViolationWithTemplate(message)
                            .addPropertyNode(path)
                            .addPropertyNode("elements")
                            .addPropertyNode("[" + i + "].attributes")
                            .addConstraintViolation();
                    isValid = false;
                }
            }
        }
        return isValid;
    }

    private static String violationOf(String attribute, boolean allowed) {
        if (StringUtils.isBlank(attribute)) {
            return "Attribute names cannot be empty";
        }
        if (!NAME_OR_PREFIX.matcher(attribute).matches()) {
            return String.format("Attribute '%s' is not valid: '*' is allowed only at the end of a prefix that starts with a letter and holds up to 127 letters, digits, '-' and '_', such as 'data-*'", attribute);
        }
        if (allowed && attribute.toLowerCase(Locale.ROOT).startsWith(HTMX_ALIAS_PREFIX)) {
            return String.format("Attribute '%s' cannot be allowed: html-filtering always removes the data-hx-* attributes of htmx", attribute);
        }
        return null;
    }
}
