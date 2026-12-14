package com.chaitra.changeimpact.web.dto;

import com.chaitra.changeimpact.domain.ChangeType;

public record ChangeTypeView(ChangeType code, String label) {

    public static ChangeTypeView from(ChangeType type) {
        return new ChangeTypeView(type, type.label());
    }
}
