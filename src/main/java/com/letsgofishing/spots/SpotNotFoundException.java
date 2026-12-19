package com.letsgofishing.spots;

import com.letsgofishing.core.BusinessException;

/** 指定した識別子の釣り場がない。 */
public final class SpotNotFoundException extends BusinessException {

    public SpotNotFoundException(SpotId id) {
        super("spots.not-found", "spot not found: " + id.value());
    }
}
