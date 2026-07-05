package kr.adapterz.Artifact.service;


import kr.adapterz.Artifact.dto.post.PostCreateRequestDto;
import kr.adapterz.Artifact.dto.post.PostUpdateRequestDto;
import kr.adapterz.Artifact.entity.Post;
import kr.adapterz.Artifact.entity.User;
import kr.adapterz.Artifact.exception.ForbiddenException;
import kr.adapterz.Artifact.exception.InvalidInputException;
import kr.adapterz.Artifact.exception.InvalidPageException;
import kr.adapterz.Artifact.exception.NotFoundException;
import kr.adapterz.Artifact.repository.CommentRepository;
import kr.adapterz.Artifact.repository.PostLikeRepository;
import kr.adapterz.Artifact.repository.PostRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class PostService {
    private final PostRepository postRepository;
    private final CommentRepository commentRepository;
    private final PostLikeRepository postLikeRepository;
    private final UserService userService;

    public PostService(PostRepository postRepository, CommentRepository commentRepository, PostLikeRepository postLikeRepository, UserService userService) {
        this.postRepository = postRepository;
        this.commentRepository = commentRepository;
        this.postLikeRepository = postLikeRepository;
        this.userService = userService;
    }

    //게시물 생성
    @Transactional
    public Post createPost(Long userId, PostCreateRequestDto request) {
        // 1. 로그인한 사용자인지 확인하고 user에 담기
        User user = userService.requireAuthenticated(userId);
        // 2. 요청 DTO를 Post 객체로 바꾸어 저장합니다.
        return postRepository.save(new Post(user, request.getTitle(), request.getContent(), request.getImageUrl()));
    }

    //작성자 찾기
    public Post findById(Long postId) {
        return postRepository.findById(postId)
                .orElseThrow(() -> new NotFoundException("posts_not_found"));
    }

    //페이지 찾기
    public List<Post> findPage(int page, int size) {
        // 페이지 번호는 1부터 시작합니다.
        if (page < 1) throw new InvalidPageException();

        List<Post> posts = postRepository.findAll();
        int fromIndex = (page - 1) * size;

        // 게시글이 있는데 시작 위치가 전체 개수보다 크면 없는 페이지입니다.
        if (fromIndex >= posts.size() && !posts.isEmpty()) throw new InvalidPageException();

        int toIndex = Math.min(fromIndex + size, posts.size());
        return posts.subList(fromIndex, toIndex);
    }

    //조회수 증가
    @Transactional
    public Post findByIdAndIncreaseView(Long postId) {
        Post post = findById(postId);
        post.increaseViewsCount();
        return post;
    }

    //게시물 업데이트
    @Transactional
    public Post updatePost(Long postId, Long requestUserId, PostUpdateRequestDto request) {
        // 1. 로그인 확인
        userService.requireAuthenticated(requestUserId);

        // 2. 게시글 존재 여부와 작성자 권한 확인
        Post post = findById(postId);
        checkAuthor(post, requestUserId);

        // 3. PATCH에서 null은 미전달, 빈 문자열은 잘못된 입력입니다.
        if (request.getTitle() != null && request.getTitle().isBlank()) {
            throw new InvalidInputException("title", "title_empty");
        }
        if (request.getContent() != null && request.getContent().isBlank()) {
            throw new InvalidInputException("content", "content_empty");
        }
        // 4. 전달된 값만 변경합니다.
        post.update(request.getTitle(), request.getContent(), request.getImageUrl());
        return post;
    }

    //게시글삭제
    @Transactional
    public void deletePost(Long postId, Long requestUserId) {
        // 1. 로그인 확인
        userService.requireAuthenticated(requestUserId);

        // 2. 게시글 존재 여부와 작성자 권한 확인
        Post post = findById(postId);
        checkAuthor(post, requestUserId);

        // 3. 게시글 아래 댓글과 좋아요를 먼저 삭제한 후 게시글을 삭제합니다.
        commentRepository.deleteAllByPostId(postId);
        postLikeRepository.deleteAllByPostId(postId);
        postRepository.delete(post);
    }

    //게시굴 작성자 체크, 게시글 작성자 권한(수정삭제) 확인용
    private void checkAuthor(Post post, Long requestUserId) {
        if (!post.getUserId().equals(requestUserId)) {
            throw new ForbiddenException("forbidden_author");
        }
    }

}
