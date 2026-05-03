package com.citycomplaints.security;

import com.citycomplaints.domain.TenantContext;

/**
 * ThreadLocal holder for the current request's tenant context.
 * Populated by JwtAuthFilter after JWT validation; cleared after the request.
 * Safe with Java 21 virtual threads since ThreadLocals are scoped to the
 * virtual thread, not the carrier platform thread.
 */
public final class TenantContextHolder {

    private static final ThreadLocal<TenantContext> HOLDER = new ThreadLocal<>();

    private TenantContextHolder() {}

    public static void set(TenantContext ctx) {
        HOLDER.set(ctx);
    }

    public static TenantContext get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }
}
