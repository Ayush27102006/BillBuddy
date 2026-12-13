package com.billbuddy.service;

import com.billbuddy.dao.CategoryDAO;
import com.billbuddy.exception.BusinessException;
import com.billbuddy.exception.NotFoundException;
import com.billbuddy.model.Category;
import com.billbuddy.util.InputValidator;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Business rules for categories.
 *
 * <p>Adds two guards the original code lacked:
 * <ol>
 *   <li>A category cannot be deleted while transactions reference it (kept).</li>
 *   <li>A category's type cannot be flipped while it is in use, because that
 *       would silently corrupt every report that groups by type.</li>
 * </ol>
 */
public class CategoryService {

    private final CategoryDAO categoryDAO = new CategoryDAO();

    public int addCategory(String name, String type) throws SQLException {
        if (!InputValidator.isValidString(name)) {
            throw new BusinessException("Category name is required.");
        }
        if (!InputValidator.isValidCategoryType(type)) {
            throw new BusinessException("Category type must be INCOME or EXPENSE.");
        }
        String normalised = type.toUpperCase();
        if (categoryDAO.categoryExists(name.trim(), normalised, 0)) {
            throw new BusinessException("An " + normalised + " category named " + name.trim() + " already exists.");
        }
        return categoryDAO.addCategory(new Category(name.trim(), normalised));
    }

    public int addCategory(Category category) throws SQLException {
        int id = addCategory(category.getCategoryName(), category.getCategoryType());
        if (category.getColor() != null || category.getIcon() != null) {
            Category created = categoryDAO.getCategoryById(id);
            created.setColor(category.getColor());
            created.setIcon(category.getIcon());
            categoryDAO.updateCategory(created);
        }
        return id;
    }

    public List<Category> getAllCategories() throws SQLException {
        return categoryDAO.getAllCategories();
    }

    public List<Category> getCategoriesByType(String type) throws SQLException {
        if (!InputValidator.isValidCategoryType(type)) {
            throw new BusinessException("Category type must be INCOME or EXPENSE.");
        }
        return categoryDAO.getCategoriesByType(type.toUpperCase());
    }

    public List<Category> getCategoriesWithStats() throws SQLException {
        return categoryDAO.getCategoriesWithStats();
    }

    public Category getCategoryById(int id) throws SQLException {
        return categoryDAO.getCategoryById(id);
    }

    public boolean updateCategory(int id, String name, String type) throws SQLException {
        return updateCategory(id, name, type, null, null);
    }

    public boolean updateCategory(int id, String name, String type, String color, String icon) throws SQLException {
        if (!InputValidator.isValidString(name)) {
            throw new BusinessException("Category name is required.");
        }
        if (!InputValidator.isValidCategoryType(type)) {
            throw new BusinessException("Category type must be INCOME or EXPENSE.");
        }
        Category existing = categoryDAO.getCategoryById(id);
        if (existing == null) {
            throw new NotFoundException("Category " + id + " was not found.");
        }
        String normalised = type.toUpperCase();
        if (!normalised.equalsIgnoreCase(existing.getCategoryType()) && categoryDAO.countUsage(id) > 0) {
            throw new BusinessException(
                    "This category is already used by transactions, so its type cannot be changed. "
                            + "Create a new category instead.");
        }
        if (categoryDAO.categoryExists(name.trim(), normalised, id)) {
            throw new BusinessException("Another " + normalised + " category already uses the name " + name.trim() + ".");
        }
        existing.setCategoryName(name.trim());
        existing.setCategoryType(normalised);
        if (color != null) {
            existing.setColor(color);
        }
        if (icon != null) {
            existing.setIcon(icon);
        }
        return categoryDAO.updateCategory(existing);
    }

    public boolean deleteCategory(int id) throws SQLException {
        Category existing = categoryDAO.getCategoryById(id);
        if (existing == null) {
            throw new NotFoundException("Category " + id + " was not found.");
        }
        if (categoryDAO.isUsedByTransaction(id)) {
            throw new BusinessException("This category is used by existing transactions and cannot be deleted.");
        }
        return categoryDAO.deleteCategory(id);
    }

    /** Groups categories by type using the Stream API (used by the Categories page). */
    public Map<String, List<Category>> groupByType() throws SQLException {
        return categoryDAO.getCategoriesWithStats().stream()
                .collect(Collectors.groupingBy(Category::getCategoryType));
    }
}
