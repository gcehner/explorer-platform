package com.gregisoft.explorer.tour.api;

import com.gregisoft.explorer.tour.service.ManagementTourListException;

import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

@Provider
public class ManagementTourListExceptionMapper
        implements ExceptionMapper<ManagementTourListException> {

    @Override
    public Response toResponse(ManagementTourListException exception) {
        return Response.status(Response.Status.BAD_REQUEST)
                .entity(new ImportErrorResponse(exception.getMessage()))
                .build();
    }
}
