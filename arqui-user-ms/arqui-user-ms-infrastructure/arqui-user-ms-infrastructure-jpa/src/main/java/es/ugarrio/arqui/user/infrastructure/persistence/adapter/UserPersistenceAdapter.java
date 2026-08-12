package es.ugarrio.arqui.user.infrastructure.persistence.adapter;

import es.ugarrio.arqui.user.application.common.PageResult;
import es.ugarrio.arqui.user.application.port.out.persistence.UserRepository;
import es.ugarrio.arqui.user.application.user.command.UserSearchCriteria;
import es.ugarrio.arqui.user.domain.exception.EmailAlreadyExistsException;
import es.ugarrio.arqui.user.domain.model.User;
import es.ugarrio.arqui.user.domain.model.UserId;
import es.ugarrio.arqui.user.infrastructure.persistence.entity.RoleJpaEntity;
import es.ugarrio.arqui.user.infrastructure.persistence.entity.UserJpaEntity;
import es.ugarrio.arqui.user.infrastructure.persistence.mapper.UserPersistenceMapper;
import es.ugarrio.arqui.user.infrastructure.persistence.repository.JpaUserRepository;
import jakarta.persistence.criteria.Join;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.criteria.Predicate;

@Component
@RequiredArgsConstructor
public class UserPersistenceAdapter implements UserRepository {
    private final JpaUserRepository jpaUserRepository;
    private final UserPersistenceMapper mapper;

    @Override
    public User save(User user) {
        try {
            return mapper.toDomain(jpaUserRepository.saveAndFlush(mapper.toEntity(user)));
        } catch (DataIntegrityViolationException ex) {
            throw new EmailAlreadyExistsException(user.email().value());
        }
    }

    @Override
    public Optional<User> findById(UserId id) { return jpaUserRepository.findById(id.value()).map(mapper::toDomain); }

    @Override
    public Optional<User> findByEmail(String email) { return jpaUserRepository.findByEmail(email).map(mapper::toDomain); }

    @Override
    public void deleteById(UserId id) { jpaUserRepository.deleteById(id.value()); }

    @Override
    public PageResult<User> findAll(UserSearchCriteria criteria) {
        Specification<UserJpaEntity> spec = buildSpecification(criteria);
        Sort sort = Sort.by(
                "DESC".equalsIgnoreCase(criteria.direction())
                        ? Sort.Direction.DESC
                        : Sort.Direction.ASC,
                criteria.sort() != null ? criteria.sort() : "firstName"
        );
        PageRequest pageable = PageRequest.of(criteria.page(), criteria.size(), sort);
        Page<UserJpaEntity> page = jpaUserRepository.findAll(spec, pageable);
        return new PageResult<>(
                page.getContent().stream().map(mapper::toDomain).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
    }

    private Specification<UserJpaEntity> buildSpecification(UserSearchCriteria criteria) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (criteria.search() != null && !criteria.search().isBlank()) {
                var pattern = "%" + criteria.search().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("firstName")), pattern),
                        cb.like(cb.lower(root.get("lastName")), pattern),
                        cb.like(cb.lower(root.get("email")), pattern)
                ));
            }

            if (criteria.status() != null) {
                predicates.add(cb.equal(root.get("status"), criteria.status()));
            }

            if (criteria.roleName() != null && !criteria.roleName().isBlank()) {
                Join<UserJpaEntity, RoleJpaEntity> rolesJoin = root.join("roles");
                predicates.add(cb.equal(rolesJoin.get("name"), criteria.roleName()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
