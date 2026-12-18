package com.gregisoft.explorer.tour.api;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.gregisoft.explorer.tour.service.PhotoService;
import com.gregisoft.explorer.tour.service.TourUpdateException;
import io.smallrye.common.annotation.Blocking;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HEAD;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import java.util.List;

@Blocking
@Path("/api/management/tours/{id}")
@Produces(MediaType.APPLICATION_JSON)
public class ManagementPhotoResource {
    private final PhotoService photos;
    private final PhotoMediaResponse media;
    private final boolean maintenance;

    public ManagementPhotoResource(PhotoService photos, PhotoMediaResponse media,
            @org.eclipse.microprofile.config.inject.ConfigProperty(name = "explorer.photos.maintenance", defaultValue = "false")
            boolean maintenance) {
        this.photos = photos;
        this.media = media;
        this.maintenance = maintenance;
    }

    @GET
    @Path("/photos")
    public Response list(@PathParam("id") long tourId) {
        return json(Response.ok(photos.list(tourId)));
    }

    @POST
    @Path("/photos")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    public Response upload(@PathParam("id") long tourId, @RestForm(FileUpload.ALL) List<FileUpload> files) {
        requireWritable();
        if (files == null || files.size() != 1 || !"file".equals(files.getFirst().name())) {
            throw TourUpdateException.badRequest("Submit exactly one photograph in the multipart field 'file'.");
        }
        FileUpload file = files.getFirst();
        return json(Response.status(Response.Status.CREATED)
                .entity(photos.upload(tourId, file.uploadedFile(), file.fileName(), file.size())));
    }

    @PATCH
    @Path("/photos/{photoId}")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response patch(@PathParam("id") long tourId, @PathParam("photoId") long photoId, ObjectNode body) {
        requireWritable();
        return json(Response.ok(photos.patch(tourId, photoId, body)));
    }

    @DELETE
    @Path("/photos/{photoId}")
    public Response delete(@PathParam("id") long tourId, @PathParam("photoId") long photoId) {
        requireWritable();
        photos.delete(tourId, photoId);
        return json(Response.noContent());
    }

    @PUT
    @Path("/photos/order")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response order(@PathParam("id") long tourId, ObjectNode body) {
        requireWritable();
        return json(Response.ok(photos.reorder(tourId, body)));
    }

    @PUT
    @Path("/cover-photo")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response cover(@PathParam("id") long tourId, ObjectNode body) {
        requireWritable();
        return json(Response.ok(photos.cover(tourId, body)));
    }

    @GET
    @Path("/photos/{photoId}/{variant}")
    @Produces(MediaType.WILDCARD)
    public Response image(@PathParam("id") long tourId, @PathParam("photoId") long photoId,
                          @PathParam("variant") String variant) {
        return media.media(tourId, photoId, variant, true, false);
    }

    @HEAD
    @Path("/photos/{photoId}/{variant}")
    @Produces(MediaType.WILDCARD)
    public Response imageHeaders(@PathParam("id") long tourId, @PathParam("photoId") long photoId,
                                 @PathParam("variant") String variant) {
        return media.media(tourId, photoId, variant, true, true);
    }

    private void requireWritable() {
        if (maintenance) throw TourUpdateException.photoError(503, "Photo writes are paused for maintenance.");
    }

    private static Response json(Response.ResponseBuilder builder) {
        return builder.header("Cache-Control", "no-store").build();
    }
}
