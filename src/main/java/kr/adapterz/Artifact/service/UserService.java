package kr.adapterz.Artifact.service;

import kr.adapterz.Artifact.dto.user.PasswordUpdateRequestDto;
import kr.adapterz.Artifact.dto.user.UserProfileUpdateRequestDto;
import kr.adapterz.Artifact.dto.user.UserSignupRequestDto;
import kr.adapterz.Artifact.entity.User;
import kr.adapterz.Artifact.exception.AuthenticationException;
import kr.adapterz.Artifact.exception.InvalidInputException;
import kr.adapterz.Artifact.exception.NotFoundException;
import kr.adapterz.Artifact.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

//@Transactional(readOnly = true)로 조회를 기본으로 두고 CURD 메소드부분만 @Transactional을 붙이는게 깔끔하다
//@RequiredArgsConstructor -> Lombok 라이브러리에서 제공하는 어노테이션, 필수인자를 가진 생성자를 자동을 생성
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {
    //의존성 주입
    private final UserRepository userRepository;

    //회원가입
    @Transactional
    public User signup(UserSignupRequestDto request) {
        // 1. 어노테이션만으로 확인하기 어려운 중복값을 검사
        //이메일 중복확인-> 참이 오면 중복임으로 에러 메세지
        if (userRepository.existsByEmailIgnoreCase(request.getEmail())) {
            throw new InvalidInputException("email", "email_duplicate");
        }
        //닉네임 중복
        if (userRepository.existsByNickname(request.getNickname())) {
            throw new InvalidInputException("nickname", "nickname_duplicate");
        }
        // 2. 비밀번호와 비밀번호확인 검사
        if (!request.getPassword().equals(request.getPasswordCheck())) {
            throw new InvalidInputException("password_check", "password_check_invalid");
        }
        // 3.위에 검사 통과후 저장합니다.
        return userRepository.save(new User(
                request.getEmail(),
                request.getPassword(),
                request.getNickname(),
                request.getProfileImage()
        ));
    }

    //유저찾기
    public User findById(Long userId) {
        //사용자ID로 찾고 NULL일때 (.orElseThrow) 예외
        return userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("user_not_found"));
    }

    //List<User>를 Map<Long, String>으로 바꾸고 반환
    // 묶어서 보냄 N+1 문제 방지
    public Map<Long, String> findNicknameMapByIds(Set<Long> userIds) {
        // 1. 래포에서 변경한 이름 맞춰주기
        List<User> users = userRepository.findAllById(userIds);
        // 2. 유저Id, 유저닉네임을 묶어서 보냄
        return users.stream()
                .collect(Collectors.toMap(
                        user -> user.getId(),
                        user -> user.getNickname()
                ));
    }

    //인증 부분
    public User requireAuthenticated(Long userId) {
        // Spring Security를 사용하지 않으므로 X-USER-ID 헤더로 로그인 여부를 확인합니다.
        if (userId == null) {
            throw new AuthenticationException("unauthorized");
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AuthenticationException("unauthorized"));

        if (user.isDeleted()) {
            throw new AuthenticationException("unauthorized"); //탈퇴한 유저 막기
        }

        return user;
    }

    //로그인
    public User login(String email, String password) {
        // 이메일과 비밀번호 중 하나라도 일치하지 않으면 같은 401 응답을 보냅니다.
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new AuthenticationException("email_password_check"));

        if (!user.getPassword().equals(password)) {
            throw new AuthenticationException("email_password_check");
        }
        if (user.isDeleted()) {
            throw new AuthenticationException("email_password_check");
        }
        return user;
    }

    //프로필수정
    @Transactional
    public User updateProfile(Long userId, UserProfileUpdateRequestDto request) {
        // 1. 로그인한 사용자인지 확인합니다.
        User user = requireAuthenticated(userId);

        // 2. 다른 사용자가 이미 사용 중인 닉네임인지 확인합니다.
        if (userRepository.existsByNicknameAndIdNot(request.getNickname(), userId)) {
            throw new InvalidInputException("nickname", "nickname_duplicate");
        }
        // 3. 검사를 통과하면 프로필을 변경합니다.
        user.updateProfile(request.getNickname(), request.getProfileImage());
        return user;
    }

    //pw 변경
    @Transactional
    public void updatePassword(Long userId, PasswordUpdateRequestDto request) {
        // 1. 로그인 확인
        User user = requireAuthenticated(userId);

        // 2. 새 비밀번호와 확인 값 비교
        if (!request.getPassword().equals(request.getPasswordCheck())) {
            throw new InvalidInputException("password_check", "password_check_not_same");
        }
        // 3. 비밀번호 변경
        user.updatePassword(request.getPassword());
    }

    //사용자 삭제 -> 실제 row를 삭제하지 않고 탈퇴 시각만 기록하는 소프트 삭제 방식
    @Transactional
    public void delete(Long userId) {
        // 1. 로그인한 사용자
        User user = requireAuthenticated(userId);
        // 2. 사용자는 DB에 남기고 deletedAt만 채우기
        user.softDelete();

        /*
         * 이전 삭제 방식: 전부 찾고 삭제,
         * 탈퇴시 사용자가 작성한 댓글, 좋아요, 게시글, 회원 row를 실제값 삭제
         *
         * for (Post post : postRepository.findByUserId(userId)) {
         *     commentRepository.deleteAllByPostId(post.getId());
         *     postLikeRepository.deleteAllByPostId(post.getId());
         * }
         *
         * commentRepository.deleteAllByUserId(userId);
         * postLikeRepository.deleteAllByUserId(userId);
         * postRepository.deleteAllByUserId(userId);
         *
         * //진짜로 삭제하는 부분
         * userRepository.delete(user);
         */
    }

}
