package com.coresolution.consultation.dto;

import java.io.IOException;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;

/**
 * JSON 정수 토큰만 받는 Integer 역직렬화기. 소수(20.5)·문자열("20")·불리언은 잘라 쓰지 않고 거부한다
 * (Jackson 기본 ACCEPT_FLOAT_AS_INT 는 20.5 → 20 으로 조용히 자른다).
 * 거부 시 HttpMessageNotReadableException → 400.
 *
 * @author CoreSolution
 * @since 2026-12-17
 */
public class StrictIntegerDeserializer extends StdDeserializer<Integer> {

    private static final long serialVersionUID = 1L;

    public StrictIntegerDeserializer() {
        super(Integer.class);
    }

    @Override
    public Integer deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
        if (p.currentToken() != JsonToken.VALUE_NUMBER_INT) {
            return (Integer) ctxt.handleUnexpectedToken(Integer.class, p);
        }
        if (p.getNumberType() != JsonParser.NumberType.INT) {
            return (Integer) ctxt.handleWeirdNumberValue(Integer.class, p.getNumberValue(),
                    "integer out of range");
        }
        return p.getIntValue();
    }

    @Override
    public Integer getNullValue(DeserializationContext ctxt) {
        return null;
    }
}
