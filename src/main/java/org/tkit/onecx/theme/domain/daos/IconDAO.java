package org.tkit.onecx.theme.domain.daos;

import static org.tkit.quarkus.jpa.utils.QueryCriteriaUtil.addSearchStringPredicate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.NoResultException;
import jakarta.persistence.criteria.Predicate;
import jakarta.transaction.Transactional;

import org.tkit.onecx.theme.domain.models.Icon;
import org.tkit.onecx.theme.domain.models.Icon_;
import org.tkit.onecx.theme.domain.models.Image_;
import org.tkit.quarkus.jpa.daos.AbstractDAO;
import org.tkit.quarkus.jpa.exceptions.DAOException;

@ApplicationScoped
public class IconDAO extends AbstractDAO<Icon> {

    public Icon findByNameAndRefId(String parentName, String refId) {
        try {
            var cb = this.getEntityManager().getCriteriaBuilder();
            var cq = cb.createQuery(Icon.class);
            var root = cq.from(Icon.class);
            cq.where(cb.and(cb.equal(root.get(Icon_.REF_ID), refId), cb.equal(root.get(Icon_.NAME), parentName)));
            return this.getEntityManager().createQuery(cq).getSingleResult();
        } catch (NoResultException ex) {
            return null;
        } catch (Exception e) {
            throw new DAOException(IconDAO.ErrorKeys.FIND_ENTITY_BY_PARENT_NAME_FAILED, e);
        }
    }

    @Transactional(value = Transactional.TxType.REQUIRED, rollbackOn = DAOException.class)
    public void deleteQueryByRefId(String refId) throws DAOException {
        try {
            var cq = deleteQuery();
            var root = cq.from(Icon.class);
            var cb = this.getEntityManager().getCriteriaBuilder();

            cq.where(cb.equal(root.get(Image_.REF_ID), refId));
            getEntityManager().createQuery(cq).executeUpdate();
            getEntityManager().flush();
        } catch (Exception e) {
            throw handleConstraint(e, IconDAO.ErrorKeys.FAILED_TO_DELETE_BY_REF_ID_QUERY);
        }
    }

    @Transactional(Transactional.TxType.SUPPORTS)
    public Stream<Icon> findIconsByRefIdPrefixAndNames(String refId, String prefix, Set<String> iconNames,
            Boolean locked) {
        try {
            var cb = this.getEntityManager().getCriteriaBuilder();
            var cq = cb.createQuery(Icon.class);
            var root = cq.from(Icon.class);
            List<Predicate> predicates = new ArrayList<>();
            addSearchStringPredicate(predicates, cb, root.get(Icon_.REF_ID), refId);
            addSearchStringPredicate(predicates, cb, root.get(Icon_.PREFIX), prefix);
            if (!iconNames.isEmpty()) {
                predicates.add(root.get(Icon_.name).in(iconNames));
            }
            if (locked != null) {
                predicates.add(cb.equal(root.get(Icon_.locked), locked));
            }

            cq.where(cb.and(predicates.toArray(new Predicate[0])));

            return this.getEntityManager().createQuery(cq).getResultStream();

        } catch (Exception ex) {
            throw new DAOException(IconDAO.ErrorKeys.ERROR_FIND_ICONS_BY_REF_ID_PREFIX_AND_NAMES, ex);
        }
    }

    @Transactional(Transactional.TxType.SUPPORTS)
    public Set<String> findIconNamesByRefIdAndPrefix(String refId, String prefix) {
        try {
            var cb = this.getEntityManager().getCriteriaBuilder();
            var cq = cb.createQuery(String.class);
            var root = cq.from(Icon.class);
            cq.select(root.get(Icon_.name))
                    .where(cb.and(cb.equal(root.get(Icon_.REF_ID), refId), cb.equal(root.get(Icon_.PREFIX), prefix)));
            return new HashSet<>(this.getEntityManager().createQuery(cq).getResultList());
        } catch (Exception ex) {
            throw new DAOException(IconDAO.ErrorKeys.ERROR_FIND_ICON_NAMES_BY_REF_ID_AND_PREFIX, ex);
        }
    }

    @Transactional(Transactional.TxType.SUPPORTS)
    public int countByRefIdAndPrefix(String refId, String prefix) {
        try {
            var cb = this.getEntityManager().getCriteriaBuilder();
            var cq = cb.createQuery(Long.class);
            var root = cq.from(Icon.class);
            cq.select(cb.count(root))
                    .where(cb.and(cb.equal(root.get(Icon_.REF_ID), refId), cb.equal(root.get(Icon_.PREFIX), prefix)));
            return this.getEntityManager().createQuery(cq).getSingleResult().intValue();
        } catch (Exception ex) {
            throw new DAOException(IconDAO.ErrorKeys.ERROR_COUNT_ICONS_BY_REF_ID_AND_PREFIX, ex);
        }
    }

    /**
     * Returns the names of the icons of the iconset which are not locked.
     */
    @Transactional(Transactional.TxType.SUPPORTS)
    public Set<String> findIconNamesByRefIdAndPrefixAndNotLocked(String refId, String prefix) {
        try {
            var cb = this.getEntityManager().getCriteriaBuilder();
            var cq = cb.createQuery(String.class);
            var root = cq.from(Icon.class);
            cq.select(root.get(Icon_.name))
                    .where(cb.and(cb.equal(root.get(Icon_.REF_ID), refId), cb.equal(root.get(Icon_.PREFIX), prefix),
                            cb.isFalse(root.get(Icon_.locked))));
            return new HashSet<>(this.getEntityManager().createQuery(cq).getResultList());
        } catch (Exception ex) {
            throw new DAOException(IconDAO.ErrorKeys.ERROR_FIND_ICON_NAMES_BY_REF_ID_AND_PREFIX, ex);
        }
    }

    @Transactional(value = Transactional.TxType.REQUIRED, rollbackOn = DAOException.class)
    public void deleteQueryByRefIdAndPrefix(String refId, String prefix) throws DAOException {
        try {
            var cq = deleteQuery();
            var root = cq.from(Icon.class);
            var cb = this.getEntityManager().getCriteriaBuilder();

            // locked icons are kept
            cq.where(cb.and(cb.equal(root.get(Icon_.REF_ID), refId), cb.equal(root.get(Icon_.PREFIX), prefix),
                    cb.isFalse(root.get(Icon_.locked))));
            getEntityManager().createQuery(cq).executeUpdate();
            getEntityManager().flush();
        } catch (Exception e) {
            throw handleConstraint(e, IconDAO.ErrorKeys.FAILED_TO_DELETE_BY_REF_ID_AND_PREFIX_QUERY);
        }
    }

    public enum ErrorKeys {
        FIND_ENTITY_BY_PARENT_NAME_FAILED,
        FAILED_TO_DELETE_BY_REF_ID_QUERY,
        FAILED_TO_DELETE_BY_REF_ID_AND_PREFIX_QUERY,
        ERROR_FIND_ICONS_BY_REF_ID_PREFIX_AND_NAMES,
        ERROR_FIND_ICON_NAMES_BY_REF_ID_AND_PREFIX,
        ERROR_COUNT_ICONS_BY_REF_ID_AND_PREFIX
    }
}
