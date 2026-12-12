package com.seqwawa.seq.network;

import com.google.gson.annotations.SerializedName;

public record TreasuryOutRequest(
        String type,
        @SerializedName("request_id") String requestId,
        String amount,
        String payouter,
        String reason) {

    public static final String TYPE = "treasury_out";

    public TreasuryOutRequest(String requestId, String amount, String payouter, String reason) {
        this(TYPE, requestId, amount, payouter, reason);
    }
}
