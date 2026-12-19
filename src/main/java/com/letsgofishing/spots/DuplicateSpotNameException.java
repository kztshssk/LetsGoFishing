package com.letsgofishing.spots;

import com.letsgofishing.core.BusinessException;

/** 同じ名前（前後の空白を除いて一致）の別の釣り場がある。 */
public final class DuplicateSpotNameException extends BusinessException {

    public DuplicateSpotNameException(String name) {
        super("spots.duplicate-name", "spot name already exists: " + name);
    }
}
