package com.fit.fitnessapp.experiment.domain;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.time.*;
import static org.assertj.core.api.Assertions.*;
class QuestionReviewTest {
    @ParameterizedTest @CsvSource({
        "2026-03-29,02:30,Europe/Berlin,,INVALID_REVIEW_TIME",
        "2026-10-25,02:30,Europe/Berlin,,AMBIGUOUS_REVIEW_TIME",
        "2026-10-25,02:30,Europe/Berlin,+03:00,INVALID_REVIEW_TIME",
        "2026-10-25,02:30,Europe/Berlin,+02:00,2026-10-25T00:30:00Z",
        "2026-10-25,02:30,Europe/Berlin,+01:00,2026-10-25T01:30:00Z",
        "2026-09-21,09:00,Europe/Chisinau,,2026-09-21T06:00:00Z"
    })
    void localTimeRequiresAnExplicitChoiceAtDstOverlap(String date,String time,String zone,String offset,String expected){
        if(expected.endsWith("TIME"))assertThatThrownBy(()->QuestionReview.resolve(LocalDate.parse(date),LocalTime.parse(time),zone,offset)).hasMessage(expected);
        else assertThat(QuestionReview.resolve(LocalDate.parse(date),LocalTime.parse(time),zone,offset).dueAt()).isEqualTo(Instant.parse(expected));
    }
    @Test void readingTimeDoesNotCompleteReviewAndChangesRequireTheSavedVersion(){
        Clock clock=Clock.fixed(Instant.parse("2026-09-20T10:00:00Z"),ZoneOffset.UTC);
        var review=QuestionReview.schedule(1L,2L,null,QuestionReview.resolve(LocalDate.parse("2026-09-21"),LocalTime.of(9,0),"UTC",null),clock);
        assertThat(review.dueState(clock.instant())).isEqualTo("UPCOMING");
        assertThat(review.dueState(Instant.parse("2026-09-21T09:00:00Z"))).isEqualTo("DUE");
        assertThat(review.dueState(Instant.parse("2026-09-22T00:00:00Z"))).isEqualTo("OVERDUE");
        assertThat(review.status()).isEqualTo("SCHEDULED");
        var moved=review.reschedule(0,QuestionReview.resolve(LocalDate.parse("2026-09-22"),LocalTime.of(10,0),"UTC",null),clock);
        assertThat(moved.version()).isEqualTo(1);
        assertThatThrownBy(()->moved.finish(0,"COMPLETED","Обдумал",clock)).hasMessage("VERSION_CONFLICT");
        var done=moved.finish(1,"COMPLETED","Обдумал",clock);
        assertThat(done.dueState(Instant.parse("2026-09-25T10:00:00Z"))).isEqualTo("COMPLETED");
        assertThatThrownBy(()->done.finish(2,"CANCELLED",null,clock)).hasMessage("REVIEW_STATE_CONFLICT");
    }
}
