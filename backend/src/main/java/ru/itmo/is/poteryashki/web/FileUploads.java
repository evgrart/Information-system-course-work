package ru.itmo.is.poteryashki.web;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import ru.itmo.is.poteryashki.service.AuctionService;
import ru.itmo.is.poteryashki.service.CourseQueries;
import ru.itmo.is.poteryashki.service.ListingService;

import java.io.IOException;
import java.util.function.ToLongFunction;

@Component
@RequiredArgsConstructor
public class FileUploads {
    private final PrivateFiles files;
    private final CourseQueries queries;
    private final ListingService listings;
    private final AuctionService auctions;

    public long photo(long actor, long listing, MultipartFile file, int position) throws IOException {
        queries.ownedListing(actor, listing);
        return persist(files.image(file, "listings/" + listing), object ->
                listings.attachImage(actor, listing, object.key(), object.type(), object.size(), position));
    }

    public long permission(long actor, long listing, String basis, MultipartFile file) throws IOException {
        queries.ownedListing(actor, listing);
        return persist(files.evidence(file, actor), object ->
                auctions.requestPermission(actor, listing, basis, object.key()));
    }

    private long persist(PrivateFiles.Stored file, ToLongFunction<PrivateFiles.Stored> save) throws IOException {
        try {
            return save.applyAsLong(file);
        } catch (RuntimeException failure) {
            try {
                files.delete(file.key());
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }
}
