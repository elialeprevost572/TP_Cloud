package lum.common.testing;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.testcontainers.DockerClientFactory;

/** Ignore les tests d'API quand Docker n'est pas disponible (ils ont besoin d'un vrai PostgreSQL). */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ExtendWith(RequiresDocker.Condition.class)
public @interface RequiresDocker {

    class Condition implements ExecutionCondition {
        @Override
        public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
            boolean ok;
            try {
                ok = DockerClientFactory.instance().isDockerAvailable();
            } catch (Throwable e) {
                ok = false;
            }
            return ok ? ConditionEvaluationResult.enabled("Docker disponible")
                    : ConditionEvaluationResult.disabled("Docker indisponible : tests d'API ignorés");
        }
    }
}
