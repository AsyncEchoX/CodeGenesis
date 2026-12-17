package com.codegenesis.platform.version;

import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.exception.ErrorCode;

/** Only a defect in the candidate may trigger another developer call. */
final class CandidateRejected extends BusinessException {
    CandidateRejected(String reason) {
        super(ErrorCode.OPERATION_ERROR, reason);
    }
}
