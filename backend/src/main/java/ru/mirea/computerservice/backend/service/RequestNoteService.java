package ru.mirea.computerservice.backend.service;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mirea.computerservice.backend.domain.Role;
import ru.mirea.computerservice.backend.domain.RepairRequest;
import ru.mirea.computerservice.backend.domain.RequestNote;
import ru.mirea.computerservice.backend.domain.UserAccount;
import ru.mirea.computerservice.backend.dto.RequestNoteDtos.NoteRequest;
import ru.mirea.computerservice.backend.dto.RequestNoteDtos.NoteResponse;
import ru.mirea.computerservice.backend.error.ConflictException;
import ru.mirea.computerservice.backend.error.NotFoundException;
import ru.mirea.computerservice.backend.repository.RequestNoteRepository;
import ru.mirea.computerservice.backend.repository.RepairRequestRepository;
import ru.mirea.computerservice.backend.security.CurrentUserService;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Управляет заметками и авторскими правами на их изменение. */
@Service
public class RequestNoteService {
    private final RequestNoteRepository notes;
    private final RepairRequestRepository requests;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public RequestNoteService(RequestNoteRepository notes, RepairRequestRepository requests,
                       CurrentUserService currentUser, AuditService audit) {
        this.notes = notes;
        this.requests = requests;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<NoteResponse> list(UUID requestId) {
        requireRequest(requestId);
        return notes.findByRequestIdOrderByPinnedDescCreatedAtDescIdAsc(requestId).stream().map(RequestNoteService::toResponse).toList();
    }

    @Transactional
    public NoteResponse create(UUID requestId, NoteRequest request) {
        RepairRequest parent = writable(requestId);
        UserAccount actor = currentUser.requireEntity();
        RequestNote note = new RequestNote(UUID.randomUUID(), parent, actor, request.body().trim(), request.pinned());
        note = notes.saveAndFlush(note);
        audit.record("NOTE_CREATED", "REQUEST_NOTE", note.getId(), "Добавлена заметка к заявке", Map.of("requestId", requestId));
        return toResponse(note);
    }

    @Transactional
    public NoteResponse update(UUID requestId, UUID noteId, NoteRequest request) {
        RequestNote note = requireNote(requestId, noteId);
        writable(requestId);
        UserAccount actor = currentUser.requireEntity();
        assertOwnerOrAdmin(note, actor);
        Validation.version(request.version(), note.getVersion());
        note.setBody(request.body().trim());
        note.setPinned(request.pinned());
        notes.flush();
        audit.record("NOTE_UPDATED", "REQUEST_NOTE", noteId, "Изменена заметка", Map.of("requestId", requestId));
        return toResponse(note);
    }

    @Transactional
    public void delete(UUID requestId, UUID noteId) {
        RequestNote note = requireNote(requestId, noteId);
        writable(requestId);
        UserAccount actor = currentUser.requireEntity();
        assertOwnerOrAdmin(note, actor);
        notes.delete(note);
        audit.record("NOTE_DELETED", "REQUEST_NOTE", noteId, "Удалена заметка", Map.of("requestId", requestId));
    }

    private RepairRequest writable(UUID id) {
        RepairRequest parent = requests.findForUpdateById(id).orElseThrow(() -> new NotFoundException("Заявка не найдена"));
        if (parent.isArchived()) throw new ConflictException("Заявка в архиве");
        return parent;
    }

    private RepairRequest requireRequest(UUID id) {
        return requests.findById(id).orElseThrow(() -> new NotFoundException("Заявка не найдена"));
    }

    private RequestNote requireNote(UUID requestId, UUID noteId) {
        return notes.findByIdAndRequestId(noteId, requestId).orElseThrow(() -> new NotFoundException("Заметка не найдена"));
    }

    private static void assertOwnerOrAdmin(RequestNote note, UserAccount actor) {
        if (!note.getAuthor().getId().equals(actor.getId()) && !actor.getRoles().contains(Role.ADMIN)) {
            throw new AccessDeniedException("Изменить заметку может автор или администратор");
        }
    }

    private static NoteResponse toResponse(RequestNote note) {
        return new NoteResponse(note.getId(), note.getRequest().getId(), note.getAuthor().getId(),
                note.getAuthor().getDisplayName(), note.getBody(), note.isPinned(),
                note.getCreatedAt(), note.getUpdatedAt(), note.getVersion());
    }
}
