package dev.citypulse.app;

import dev.citypulse.hotspots.domain.model.CellNotFoundException;
import dev.citypulse.hotspots.geo.domain.model.NtaNotFoundException;
import dev.citypulse.kernel.InvalidCellIdException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

// TODO section 12.5: add JWT / Spring Security; keep open during development.
@RestControllerAdvice
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(InvalidCellIdException.class)
    ProblemDetail handleInvalidCellId(InvalidCellIdException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        pd.setTitle("Invalid Cell ID");
        return pd;
    }

    @ExceptionHandler(CellNotFoundException.class)
    ProblemDetail handleCellNotFound(CellNotFoundException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        pd.setTitle("Cell Not Found");
        return pd;
    }

    @ExceptionHandler(NtaNotFoundException.class)
    ProblemDetail handleNtaNotFound(NtaNotFoundException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        pd.setTitle("NTA Not Found");
        return pd;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail handleIllegalArgument(IllegalArgumentException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        pd.setTitle("Bad Request");
        return pd;
    }
}
