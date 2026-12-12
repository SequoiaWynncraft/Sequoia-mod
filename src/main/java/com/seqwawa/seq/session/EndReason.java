package com.seqwawa.seq.session;

import com.seqwawa.seq.network.auth.AuthErrorCode;

public sealed interface EndReason {

    EndReason SIGN_OUT = new SignOut();

    EndReason CLEAR_SESSION = new ClearSession();

    record AccountSwitch(boolean keepSignIn) implements EndReason {}

    record SignOut() implements EndReason {}

    record ClearSession() implements EndReason {}

    record TokenRejected(String token, AuthErrorCode code, String message) implements EndReason {
        @Override
        public String toString() {
            return "TokenRejected[code=" + code + ", message=" + message + "]";
        }
    }
}
