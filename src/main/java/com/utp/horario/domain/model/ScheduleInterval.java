package com.utp.horario.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleInterval {
    private String id;
    private String periodName;
    /** Código canónico del periodo en PAO (ej. "2263"). Identidad estable; el nombre es solo etiqueta. */
    private String periodCode;
    private Integer weekNumber;
    private Integer totalWeeks;
    private LocalDate startDate;
    private LocalDate endDate;
    private List<Course> courses;
    private List<ClassSession> classes;
    /** Estado del enriquecimiento de catálogo: "COMPLETE" o "PARTIAL". */
    private String enrichmentStatus;
}
