package com.smarterp.security;

import java.lang.annotation.*;

/** 接口所需 RBAC 权限码，多个时满足其一即可。 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePerm {
    String[] value();
}
