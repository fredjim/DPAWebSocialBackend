package com.infsis.socialpagebackend.replies.services;

import com.infsis.socialpagebackend.authentication.models.Users;
import com.infsis.socialpagebackend.authentication.repositories.UserRepository;
import com.infsis.socialpagebackend.comments.models.Comment;
import com.infsis.socialpagebackend.comments.repositories.CommentRepository;
import com.infsis.socialpagebackend.configuration.AppUrlProperties;
import com.infsis.socialpagebackend.moderation.dtos.ModerationResponse;
import com.infsis.socialpagebackend.moderation.enums.ContentType;
import com.infsis.socialpagebackend.moderation.exceptions.ContentBlockedException;
import com.infsis.socialpagebackend.moderation.services.ModerationPipeline;
import com.infsis.socialpagebackend.posts.dtos.ReactionCounterDTO;
import com.infsis.socialpagebackend.posts.dtos.ReactionItemDTO;
import com.infsis.socialpagebackend.reactions.models.EmojiType;
import com.infsis.socialpagebackend.replies.dto.ReplyDTO;
import com.infsis.socialpagebackend.exceptions.NotFoundException;
import com.infsis.socialpagebackend.reactions.models.ReplyReaction;
import com.infsis.socialpagebackend.reactions.repositories.EmojiTypeRepository;
import com.infsis.socialpagebackend.reactions.repositories.ReplyReactionRepository;
import com.infsis.socialpagebackend.replies.model.Reply;
import com.infsis.socialpagebackend.replies.repository.ReplyRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class ReplyService {

    private static final String ANONYMOUS_USER = "anonymousUser";


    @Autowired
    private ReplyRepository replyRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CommentRepository commentRepository;

    @Autowired
    private EmojiTypeRepository emojiTypeRepository;

    @Autowired
    private ReplyReactionRepository replyReactionRepository;

    @Autowired
    private ModerationPipeline moderationPipeline;

    @Autowired
    private AppUrlProperties appUrlProperties;

    public List<ReplyDTO> getRepliesByCommentUuid(String commentUuid) {
        List<Reply> replies = replyRepository.findByCommentUuid(commentUuid);
        
        // 📌 Construimos la jerarquía de respuestas
        return buildReplyTree(replies, null);
    }
    
   
    private List<ReplyDTO> buildReplyTree(List<Reply> replies, String parentReplyUuid) {
        return replies.stream()
                .filter(reply -> {
                    if (parentReplyUuid == null) {
                        return reply.getParentReply() == null; // Respuestas de primer nivel
                    } else {
                        return reply.getParentReply() != null && reply.getParentReply().getUuid().equals(parentReplyUuid);
                    }
                })
                .map(reply -> {
                    ReplyDTO dto = convertToDTO(reply);
                    dto.setReactions(getReplyReactionCounterDTO(reply));
    
                    // 📌 Obtener respuestas hijas de forma recursiva
                    List<ReplyDTO> childReplies = buildReplyTree(replies, reply.getUuid());
                    dto.setReplies(childReplies != null ? childReplies : new ArrayList<>()); // ✅ Evita null
    
                    return dto;
                })
                .collect(Collectors.toList());
    }
    
 
    
    

    public ReplyDTO saveReply(String comment_uuid, ReplyDTO replyRequest) {
        Comment comment = commentRepository.findByUuid(comment_uuid);
        if (comment == null) {
            throw new IllegalArgumentException("Comment not found");
        }

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String email = authentication.getName();
        Users user = userRepository.findByEmail(email)
                .orElseThrow(() -> new NotFoundException("Usuario no encontrado con email: ", email));

        // ── Moderación automática ────────────────────────────────────────────
        ModerationResponse modResult = moderationPipeline.moderate(replyRequest.getContent());

        if (modResult.isRejected() || modResult.isNeedsReview()) {
            throw new ContentBlockedException(modResult.getReason());
        }

        // ── Guardar reply ────────────────────────────────────────────────────
        Reply reply = new Reply();
        reply.setComment(comment);
        reply.setContent(replyRequest.getContent());
        reply.setUser(user);

        if (replyRequest.getParentReplyUuid() != null) {
            Reply parentReply = replyRepository.findByUuid(replyRequest.getParentReplyUuid());
            if (parentReply == null) {
                throw new NotFoundException("Parent reply not found with uuid: ", replyRequest.getParentReplyUuid());
            }
            reply.setParentReply(parentReply);
        }

        reply = replyRepository.save(reply);

        // ── Guardar auditoría de moderación ──────────────────────────────────
        moderationPipeline.saveResult(modResult, reply.getUuid(), ContentType.REPLY);

        return convertToDTO(reply);
    }
    

    public void deleteReply(String uuid) {
        Reply reply = replyRepository.findByUuid(uuid);
        if (reply == null) {
            throw new NotFoundException("Reply not found with uuid: " ,uuid);
        }

        // Solo el autor de la respuesta o un ADMIN/ROOT pueden eliminarla
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        Users currentUser = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new NotFoundException("Usuario no encontrado con email: ", authentication.getName()));
        boolean isOwner = reply.getUser().getUuid().equals(currentUser.getUuid());
        boolean isRoot = currentUser.getRoles().stream()
                .anyMatch(role -> "ROOT".equals(role.getName()));
        boolean isAdmin = currentUser.getRoles().stream()
                .anyMatch(role -> "ADMIN".equals(role.getName()));
        // Un ADMIN solo puede eliminar respuestas de posts de su propia unidad
        var postInstitution = reply.getComment().getPost().getInstitution();
        boolean sameTenant = postInstitution != null
                && postInstitution.getUuid().equals(currentUser.getInstitutionId());
        if (!isOwner && !isRoot && !(isAdmin && sameTenant)) {
            throw new AccessDeniedException("No tienes permiso para eliminar esta respuesta");
        }

        replyRepository.delete(reply);
    }

    private ReplyDTO convertToDTO(Reply reply) {
        ReplyDTO dto = new ReplyDTO();
        dto.setUuid(reply.getUuid());
        dto.setCreatedDate(reply.getCreatedDate());
        dto.setContent(reply.getContent());
        dto.setName(reply.getUser().getName());
        dto.setLastName(reply.getUser().getLastName());
        dto.setUser_photo(buildUrlIfPresent(reply.getUser().getPhoto_profile_path()));
        dto.setUserId(reply.getUser().getUuid());
        dto.setParentReplyUuid(reply.getParentReply() != null ? reply.getParentReply().getUuid() : null);
    
       
        dto.setReplies(reply.getReplies() != null ? 
            reply.getReplies().stream().map(this::convertToDTO).collect(Collectors.toList()) : new ArrayList<>());
        
        return dto;
    }

    private String buildUrlIfPresent(String path) {
        if (path == null || path.isBlank()) {
            return path;
        }
        return appUrlProperties.buildResourceUrl(path);
    }


    private ReactionCounterDTO getReplyReactionCounterDTO(Reply reply) {

        ReactionCounterDTO reactionCounterDTO = new ReactionCounterDTO();

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String email = authentication.getName();

        Users user = new Users();
        if (!email.equals(ANONYMOUS_USER)) {
            user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new NotFoundException("User not found: ", email));
        }
        List<ReplyReaction> replyReactions = replyReactionRepository.findByReplyId(reply.getUuid());
        List<EmojiType> emojiTypes = emojiTypeRepository.findAll();

        List<ReactionItemDTO> reactionItemDTOList = new ArrayList<>();
        Integer totalReplyReactions = replyReactions.size();

        for (EmojiType emojiType : emojiTypes) {
            Long reactionCounter =
                    replyReactions
                            .stream()
                            .filter(replyReaction -> replyReaction.getEmojiType().getEmoji_name().equals(emojiType.getEmoji_name()))
                            .count();

            ReactionItemDTO reactionItemDTO = new ReactionItemDTO();
            reactionItemDTO.setEmoji_type(emojiType.getEmoji_name());
            reactionItemDTO.setAmount(reactionCounter.intValue());

            reactionItemDTOList.add(reactionItemDTO);
        }

        String currentUserId = !email.equals(ANONYMOUS_USER) ? user.getUuid() : "";

        Optional<ReplyReaction> optionalReplyReaction = Optional.empty();
        if (!currentUserId.isEmpty()) {
            optionalReplyReaction =
                    replyReactions
                            .stream()
                            .filter(replyReaction -> replyReaction.getUser().getUuid().equals(currentUserId))
                            .findFirst();
        }

        String currentUserEmojiReaction = "";
        if(optionalReplyReaction.isPresent()) {
            ReplyReaction currentReplyReaction = optionalReplyReaction.get();
            currentUserEmojiReaction = currentReplyReaction.getEmojiType().getEmoji_name();
        }

        reactionCounterDTO.setMy_reaction_emoji(currentUserEmojiReaction);
        reactionCounterDTO.setTotal_reactions(totalReplyReactions);
        reactionCounterDTO.setReactions_by_type(totalReplyReactions != 0 ? reactionItemDTOList : new ArrayList<>());

        return reactionCounterDTO;
    }
}