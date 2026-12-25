package com.novabank.shared.api;

import java.util.Collection;
import java.util.TreeSet;
import org.springframework.http.HttpStatus;

/** Un PATCH contient un champ qui ne peut pas être modifié : on le refuse au lieu de l'ignorer en silence. */
public class FieldNotEditableException extends BusinessException {

    private FieldNotEditableException(Collection<String> fields) {
        super("FIELD_NOT_EDITABLE", HttpStatus.BAD_REQUEST,
                "Champs non modifiables : " + String.join(", ", new TreeSet<>(fields)));
    }

    public static void throwIfAny(Collection<String> fields) {
        if (!fields.isEmpty()) {
            throw new FieldNotEditableException(fields);
        }
    }
}
