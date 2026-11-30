package edu.cool.backup.provider;

import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteMarkerEntry;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsResponse;
import software.amazon.awssdk.services.s3.model.ObjectVersion;
import software.amazon.awssdk.services.s3.paginators.ListObjectVersionsIterable;

import java.util.Iterator;
import java.util.List;

import static org.mockito.Mockito.*;

class B2BackupRemovalTest {
    @Test
    void removesAllVersionsAndMarkersForTheExactKey() throws Exception {
        S3Client s3 = mock(S3Client.class, withSettings().mockMaker(MockMakers.PROXY));
        String key = "stored-report.txt";
        var firstPage = ListObjectVersionsResponse.builder()
                .versions(ObjectVersion.builder().key(key).versionId("new").build())
                .deleteMarkers(DeleteMarkerEntry.builder().key(key).versionId("marker").build())
                .build();
        var secondPage = ListObjectVersionsResponse.builder().versions(
                ObjectVersion.builder().key(key).versionId("old").build(),
                ObjectVersion.builder().key(key + ".other").versionId("unrelated").build()).build();
        var request = ListObjectVersionsRequest.builder().bucket("test-bucket").prefix(key).build();
        var listing = new ListObjectVersionsIterable(s3, request) {
            @Override
            public Iterator<ListObjectVersionsResponse> iterator() {
                return List.of(firstPage, secondPage).iterator();
            }
        };
        when(s3.listObjectVersionsPaginator(request)).thenReturn(listing);

        new B2Provider(s3, "test-bucket").deleteBackup(key, null);

        var ordered = inOrder(s3);
        ordered.verify(s3).listObjectVersionsPaginator(request);
        for (String version : List.of("old", "new", "marker")) {
            ordered.verify(s3).deleteObject(DeleteObjectRequest.builder()
                    .bucket("test-bucket").key(key).versionId(version).build());
        }
        verifyNoMoreInteractions(s3);
    }
}
