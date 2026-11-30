package com.beyond.bycontract.shared.infrastructure;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Error;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class S3StorageService {

    private final S3Client s3Client;
    private final String bucketName;
    private final S3Presigner s3Presigner;

    public S3StorageService(S3Client s3Client, @Value("${aws.s3.bucket-name}") String bucketName, S3Presigner s3Presigner) {
        this.s3Client = s3Client;
        this.bucketName = bucketName;
        this.s3Presigner = s3Presigner;
    }

    public String uploadSignedContract(UUID idContract, MultipartFile file) {
        try {
            // Générer une clé unique pour éviter les collisions
            String extension = ".pdf";
            String fileKey= "contracts/" + idContract + "/signed_" + System.currentTimeMillis() + extension;

            PutObjectRequest putObjectRequest = PutObjectRequest.builder().bucket(bucketName).key(fileKey).contentType("application/pdf")
                    .serverSideEncryption(ServerSideEncryption.AES256).build();

            // Upload direct depuis le flux (InputStream) pour ne pas saturer la RAM
            s3Client.putObject(putObjectRequest, RequestBody.fromInputStream(file.getInputStream(), file.getSize()));

            // On retourne la clé (ex: "contracts/123.../signed_169...pdf")
            return fileKey;
        }
        catch (IOException e) {
            throw new RuntimeException("Erreur lors de la lecture du fichier PDF", e);
        }
    }

    public String getPresignedUrl(String objectKey) {
        if(objectKey == null || objectKey.isEmpty()) {
            return null;
        }

        GetObjectRequest getObjectRequest = GetObjectRequest.builder().bucket(bucketName).key(objectKey).build();
        GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(15))
                .getObjectRequest(getObjectRequest).build();

        return s3Presigner.presignGetObject(presignRequest).url().toString();
    }

    // Garde-fou : on ne supprime que les dossiers "media/{idUser}/" et "contracts/{idContrat}/"
    private static final Pattern DELETABLE_PREFIX = Pattern.compile("^(media|contracts)/[0-9a-fA-F-]{36}/$");

    /**
     * Supprime tous les objets d'un dossier S3 et retourne leur nombre. Lève une exception si S3 refuse une suppression.
     */
    public int deletePrefix(String prefix) {
        if (prefix == null || !DELETABLE_PREFIX.matcher(prefix).matches()) {
            throw new IllegalArgumentException("Préfixe S3 non autorisé : " + prefix);
        }

        int deleted = 0;
        ListObjectsV2Request listRequest = ListObjectsV2Request.builder().bucket(bucketName).prefix(prefix).build();

        // Chaque page contient au plus 1000 objets, soit la limite d'un DeleteObjects
        for (ListObjectsV2Response page : s3Client.listObjectsV2Paginator(listRequest)) {
            if (page.contents().isEmpty()) {
                continue;
            }

            List<ObjectIdentifier> identifiers = page.contents().stream()
                    .map(object -> ObjectIdentifier.builder().key(object.key()).build())
                    .toList();

            DeleteObjectsResponse response = s3Client.deleteObjects(DeleteObjectsRequest.builder()
                    .bucket(bucketName)
                    .delete(Delete.builder().objects(identifiers).quiet(true).build())
                    .build());

            if (response.hasErrors() && !response.errors().isEmpty()) {
                S3Error error = response.errors().get(0);
                throw new IllegalStateException("Suppression S3 partielle (" + error.key() + ") : " + error.message());
            }
            deleted += identifiers.size();
        }
        return deleted;
    }

    public record S3ObjectContent(byte[] content, String contentType) {}

    public void uploadBytes(String key, byte[] content, String contentType) {
        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .contentType(contentType)
                .serverSideEncryption(ServerSideEncryption.AES256)
                .build();

        s3Client.putObject(putObjectRequest, RequestBody.fromBytes(content));
    }

    public Optional<S3ObjectContent> downloadBytes(String key) {
        try {
            GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .build();

            ResponseBytes<GetObjectResponse> objectBytes = s3Client.getObjectAsBytes(getObjectRequest);
            String contentType = objectBytes.response().contentType();

            return Optional.of(new S3ObjectContent(
                    objectBytes.asByteArray(),
                    contentType != null ? contentType : MediaType.APPLICATION_OCTET_STREAM_VALUE
            ));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        }
    }
}
