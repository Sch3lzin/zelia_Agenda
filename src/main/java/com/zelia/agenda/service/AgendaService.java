package com.zelia.agenda.service;

import com.zelia.agenda.domain.agenda.Agenda;
import com.zelia.agenda.domain.agenda.AgendaRepository;
import com.zelia.agenda.domain.agenda.ClassTime;
import com.zelia.agenda.domain.agenda.Period;
import com.zelia.agenda.domain.agenda.dto.AgendaResponse;
import com.zelia.agenda.domain.agenda.dto.AgendaResponseList;
import com.zelia.agenda.domain.agenda.dto.CreateAgendaDTO;
import com.zelia.agenda.domain.agenda.dto.GetListDayDTO;
import com.zelia.agenda.domain.schoolClass.SchoolClass;
import com.zelia.agenda.domain.schoolClass.SchoolClassRepository;
import com.zelia.agenda.domain.user.User;
import com.zelia.agenda.domain.user.UserRepository;
import com.zelia.agenda.exceptions.AgendaAlreadyExistsException;
import com.zelia.agenda.exceptions.InvalidDateException;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class AgendaService {

    private final AgendaRepository agendaRepository;
    private final UserRepository userRepository;
    private final SchoolClassRepository schoolClassRepository;

    public AgendaService(AgendaRepository agendaRepository, UserRepository userRepository, SchoolClassRepository schoolClassRepository) {
        this.agendaRepository = agendaRepository;
        this.userRepository = userRepository;
        this.schoolClassRepository = schoolClassRepository;
    }

    public Agenda getAgenda(Long id) {
        return agendaRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Agendamento não encontrado: " + id));
    }

    public AgendaResponseList getListAgendaDay(GetListDayDTO dto) {
        List<Agenda> agendas = agendaRepository.findByDate(dto.date());

        List<AgendaResponse> agendaMatutino = agendas.stream()
                .filter(a -> a.getPeriod() == Period.MATUTINO)
                .map(AgendaResponse::from)
                .collect(Collectors.toList());

        List<AgendaResponse> agendaVespertina = agendas.stream()
                .filter(a -> a.getPeriod() != Period.MATUTINO)
                .map(AgendaResponse::from)
                .collect(Collectors.toList());

        return new AgendaResponseList(agendaMatutino, agendaVespertina);
    }

    public AgendaResponseList getListAgendaDayMe(Long userId, @Valid GetListDayDTO dto) {
        List<Agenda> agendas = agendaRepository.findByUserIdAndDate(userId, dto.date());

        List<AgendaResponse> agendaMatutino = agendas.stream()
                .filter(a -> a.getPeriod() == Period.MATUTINO)
                .map(AgendaResponse::from)
                .collect(Collectors.toList());

        List<AgendaResponse> agendaVespertina = agendas.stream()
                .filter(a -> a.getPeriod() != Period.MATUTINO)
                .map(AgendaResponse::from)
                .collect(Collectors.toList());

        return new AgendaResponseList(agendaMatutino, agendaVespertina);
    }

    public Agenda createAgenda(Long id, CreateAgendaDTO dto) {
        LocalDate today = LocalDate.now();
        LocalDate limit = LocalDate.now().plusWeeks(3);

        if (dto.date().isBefore(today)) {
            throw new InvalidDateException("Não é possível agendar em uma data passada.");
        }

        if (dto.date().isAfter(limit)) {
            throw new InvalidDateException("Não é possivel agendar em uma data futura à mais de 3 semanas");
        }

        User user = userRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Usuario não encontrado: " + id));

        SchoolClass schoolClass = schoolClassRepository.findById(dto.schoolClassId())
                .orElseThrow(() -> new EntityNotFoundException("Turma não encontrada: " + dto.schoolClassId()));

        if (agendaRepository.existsByPeriodAndClassTimeAndDate(dto.period(), dto.classTime(), dto.date())) {
            throw new AgendaAlreadyExistsException(conflitoMensagem(dto.period(), dto.classTime(), dto.date()));
        }

        Agenda agenda = new Agenda(
                user,
                schoolClass,
                dto.observation(),
                dto.period(),
                dto.classTime(),
                dto.date()
        );

        try {
            return agendaRepository.save(agenda);
        } catch (DataIntegrityViolationException e) {
            // Mesmo horário reservado por outra requisição entre a verificação e o insert.
            throw new AgendaAlreadyExistsException(conflitoMensagem(dto.period(), dto.classTime(), dto.date()));
        }
    }

    public Agenda updateAgenda(Long id, Long userId, CreateAgendaDTO dto, Authentication authentication) {
        Agenda agenda = agendaRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Agendamento não encontrado: " + id));

        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

        boolean isSecretario = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_SECRETARIO"));

        boolean isOwner = agenda.getUser().getId().equals(userId);

        if (!isOwner && !isAdmin && !isSecretario) {
            throw new AccessDeniedException("Você não tem permissão para atualizar esta agenda.");
        }

        SchoolClass schoolClass = schoolClassRepository.findById(dto.schoolClassId())
                .orElseThrow(() -> new EntityNotFoundException("Turma não encontrada: " + dto.schoolClassId()));

        boolean conflito = agendaRepository
                .existsByPeriodAndClassTimeAndDateAndIdNot(dto.period(), dto.classTime(), dto.date(), id);

        if (conflito) {
            throw new AgendaAlreadyExistsException(conflitoMensagem(dto.period(), dto.classTime(), dto.date()));
        }

        agenda.update(schoolClass, dto.observation(), dto.period(), dto.classTime(), dto.date());

        try {
            return agendaRepository.save(agenda);
        } catch (DataIntegrityViolationException e) {
            throw new AgendaAlreadyExistsException(conflitoMensagem(dto.period(), dto.classTime(), dto.date()));
        }
    }

    public void deleteAgenda(Long id, Long userId, Authentication authentication) {
        Agenda agenda = agendaRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Agendamento não encontrado: " + id));

        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

        boolean isSecretario = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_SECRETARIO"));

        boolean isOwner = agenda.getUser().getId().equals(userId);

        if (!isOwner && !isAdmin && !isSecretario) {
            throw new AccessDeniedException("Você não tem permissão para deletar esta agenda.");
        }

        agendaRepository.delete(agenda);
    }

    private String conflitoMensagem(Period period, ClassTime classTime, LocalDate date) {
        return "Já existe um agendamento para o período " + period +
                ", horário de aula " + classTime + " na data " + date;
    }

}
