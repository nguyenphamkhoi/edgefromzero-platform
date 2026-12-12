package com.edgefromzero.common.openapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.common.storage.StorageErrorCode;
import java.util.Arrays;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ErrorCodeCatalogTest {

    @Test
    void codes_ofCommon_areTheCodesOfItsPublicErrorCodeEnumsSorted() {
        var expected = Stream.of(CommonErrorCode.values(), StorageErrorCode.values())
                .flatMap(Arrays::stream)
                .map(ErrorCode::code)
                .sorted()
                .toList();

        assertThat(ErrorCodeCatalog.codes("com.edgefromzero.common")).containsExactlyElementsOf(expected);
    }

    @Test
    void codes_nonPublicEnum_isLeftOut() {
        assertThat(ErrorCodeCatalog.codes("com.edgefromzero.common.openapi")).doesNotContain("CATALOG_TEST_ONLY");
    }

    /** Package-private, like a test's own codes: never part of the API. */
    enum PackagePrivateCode implements ErrorCode {
        CATALOG_TEST_ONLY;

        @Override
        public String code() {
            return name();
        }

        @Override
        public HttpStatus status() {
            return HttpStatus.CONFLICT;
        }
    }
}
