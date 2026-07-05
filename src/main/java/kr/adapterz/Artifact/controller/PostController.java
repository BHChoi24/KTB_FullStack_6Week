package kr.adapterz.Artifact.controller;


import jakarta.validation.Valid;
import kr.adapterz.Artifact.dto.comment.CommentResponseDto;
import kr.adapterz.Artifact.dto.post.*;
import kr.adapterz.Artifact.entity.Comment;
import kr.adapterz.Artifact.entity.Post;
import kr.adapterz.Artifact.response.ApiResponse;
import kr.adapterz.Artifact.service.CommentService;
import kr.adapterz.Artifact.service.PostLikeService;
import kr.adapterz.Artifact.service.PostService;
import kr.adapterz.Artifact.service.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 게시글관련 API의 Controller
 * 게시글의 생성/조회/수정/삭제 규칙은 PostService가 처리
 * 사용자와 댓글 정보가 필요할 때 UserService와 CommentService를 사용
 * +게시글 좋아요부분 추가
 */
@RestController
public class PostController {
    private final PostService postService;
    private final CommentService commentService;
    private final UserService userService;
    private final PostLikeService postLikeService;

    public PostController(PostService postService, CommentService commentService, UserService userService, PostLikeService postLikeService) {
        this.postService = postService;
        this.commentService = commentService;
        this.userService = userService;
        this.postLikeService = postLikeService;
    }

    // 게시글 작성 API: POST /posts
    // 헤더에서는 작성자 번호를 받고, body에서는 제목/본문/이미지를 받습니다
    //@RequestHeader(value = "X-USER-ID", required = false) Long userId -> 헤더값을 userId로 사용, 헤더값없어도 일단 메소드 실행
    @ResponseStatus(HttpStatus.CREATED)
    @PostMapping("/posts")
    public ApiResponse<PostCreateResponseDto> createPost(
            @RequestHeader(value = "X-USER-ID", required = false) Long userId,
            @Valid @RequestBody PostCreateRequestDto request
    ) {
        // Service가 로그인 여부를 확인하고 게시글을 저장합니다.
        Post createdPost = postService.createPost(userId, request);

        // 저장된 Post를 외부에 보여 줄 응답 DTO로 변환합니다.
        return ApiResponse.of(
                "posts_add_success",
                new PostCreateResponseDto(createdPost)
        );
    }


    //게시글 목록 API: GET /posts?page=1
    //@RequestParam은 URL 뒤의 page 값을 받으며, 생략하면 1을 사용합니다.
    @GetMapping("/posts")
    public ApiResponse<List<PostListResponseDto>> getPosts(
            @RequestHeader(value = "X-USER-ID", required = false) Long userId,
            @RequestParam(defaultValue = "1") int page
    ) {
        // 1. 목록 API는 로그인한 사용자만 접근
        userService.requireAuthenticated(userId);
        // 2. 현재 페이지에 보여줄 게시글 목록가져오기
        List<Post> pagePosts = postService.findPage(page, 10);
        // 3. 게시글 목록에서 작성자userId만 모으기
        // Set은 중복을 허용하지 않기 때문에 같은 작성자가 여러 글을 썼어도 한 번만 저장 ->
        Set<Long> userIds = pagePosts.stream()
                .map(post -> post.getUserId())
                .collect(Collectors.toSet());
        // 4. userId를 key, nickname을 value로 가지는 Map을 만듭니다.
        // 이후 DTO 생성 시 userService.findById()를 반복 호출하지 않고 Map에서 닉네임을 꺼냅니다.
        Map<Long, String> nicknameMap = userService.findNicknameMapByIds(userIds);
        // 5. 게시글 목록에서 postId만 불러오기
        List<Long> postIds = pagePosts.stream()
                .map(Post::getId)
                .toList();
        // 6. postId별 댓글 수를 한 번에 조회
        Map<Long, Long> commentCountMap = commentService.countMapByPostIds(postIds);
        // 7. DTO를 만들 때 작성자 닉네임과 댓글 수를 Map에서 꺼내 사용합니다.
        List<PostListResponseDto> posts = pagePosts.stream()
                .map(post -> new PostListResponseDto(
                        post,
                        nicknameMap.get(post.getUserId()),
                        commentCountMap.getOrDefault(post.getId(), 0L)
                ))
                .toList();

        return ApiResponse.of("post_list_success", posts);
    }

    //게시글 상세 API: GET /posts/{postId}
    @GetMapping("/posts/{postId}")
    public ApiResponse<PostDetailResponseDto> getPost(
            @RequestHeader(value = "X-USER-ID", required = false) Long userId,
            @PathVariable Long postId
    ) {
        // 1. 로그인한 사용자만 상세 조회할 수 있습니다.
        userService.requireAuthenticated(userId);

        // 2. 게시글을 조회하고 조회수를 증가시킵니다.
        Post post = postService.findByIdAndIncreaseView(postId);

        // 3. 게시글에 달린 댓글 목록을 조회합니다.
        List<Comment> comments = commentService.findByPostId(postId);

        // 4. 댓글 작성자 userId를 모아 닉네임을 한 번에 조회합니다.
        Set<Long> commentUserIds = comments.stream()
                .map(Comment::getUserId)
                .collect(Collectors.toSet());
        Map<Long, String> commentNicknameMap = userService.findNicknameMapByIds(commentUserIds);

        // 5. 댓글 엔티티를 응답 DTO로 변환합니다.
        List<CommentResponseDto> commentResponses = comments.stream()
                .map(comment -> new CommentResponseDto(
                        comment,
                        commentNicknameMap.get(comment.getUserId())
                ))
                .toList();

        // 6. 게시글 작성자 닉네임을 조회하고 상세 응답을 만듭니다.
        String postNickname = userService.findById(post.getUserId()).getNickname();

        return ApiResponse.of(
                "post_detail_success",
                new PostDetailResponseDto(
                        post.getId(),
                        post.getTitle(),
                        post.getContent(),
                        postNickname,
                        post.getCreatedAt(),
                        post.getImageUrl(),
                        post.getLikesCount(),
                        Long.valueOf(commentResponses.size()),
                        post.getViewsCount(),
                        commentResponses
                )
        );
    }
    /** 여기서부터는 좋아요 기능 관련**/
    //게시글 좋아요 토글 API: 안 눌렀으면 좋아요, 이미 눌렀으면 좋아요 취소
    @PostMapping("/posts/{postId}/likes")
    public ApiResponse<PostLikeResponseDto> togglePostLike(
            @RequestHeader(value = "X-USER-ID", required = false) Long userId,
            @PathVariable Long postId
    ) {
        return ApiResponse.of("post_like_toggle_success", postLikeService.togglePostLike(userId, postId));
    }


    //게시글 수정 API: PATCH /posts/{postId} PATCH이므로 body에서 전달한 필드만 변경
    @PatchMapping("/posts/{postId}")
    public ApiResponse<PostUpdateResponseDto> updatePost(
            @RequestHeader(value = "X-USER-ID", required = false) Long userId,
            @PathVariable Long postId,
            @Valid @RequestBody PostUpdateRequestDto request
    ) {
        // Service가 로그인, 게시글 존재 여부, 작성자 권한, 빈 문자열을 차례로 검사합니다.
        Post post = postService.updatePost(postId, userId, request);
        return ApiResponse.of("update_success", new PostUpdateResponseDto(post));
    }



    //게시글 삭제 API: DELETE /posts/{postId} */
    @DeleteMapping("/posts/{postId}")
    public ApiResponse<Void> deletePost(
            @RequestHeader(value = "X-USER-ID", required = false) Long userId,
            @PathVariable Long postId
    ) {
        // 작성자 확인 후 게시글과 그 아래 댓글을 함께 삭제합니다.
        postService.deletePost(postId, userId);
        return ApiResponse.of("delete_success", null);
    }

}
