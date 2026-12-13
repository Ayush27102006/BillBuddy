package com.billbuddy.web;

import com.billbuddy.model.Category;
import com.billbuddy.service.CategoryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Category CRUD with colours, icons and usage statistics. */
@RestController
@RequestMapping("/api/categories")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    public record CategoryRequest(
            @NotBlank(message = "Category name is required.") String name,
            @Pattern(regexp = "INCOME|EXPENSE", message = "Type must be INCOME or EXPENSE.") String type,
            @Pattern(regexp = "^#([0-9A-Fa-f]{6})?$", message = "Colour must be a hex value such as #7C5CFC.")
            String color,
            String icon
    ) {
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> list(@RequestParam(required = false) String type,
                                                    @RequestParam(defaultValue = "false") boolean withStats)
            throws SQLException {
        List<Category> categories;
        if (type != null && !type.isBlank()) {
            categories = categoryService.getCategoriesByType(type);
        } else if (withStats) {
            categories = categoryService.getCategoriesWithStats();
        } else {
            categories = categoryService.getAllCategories();
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Category category : categories) {
            rows.add(toRow(category));
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("categories", rows);
        data.put("total", rows.size());
        return ApiResponse.ok(data);
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> create(@Valid @RequestBody CategoryRequest request)
            throws SQLException {
        Category category = new Category(request.name().trim(), request.type());
        category.setColor(request.color());
        category.setIcon(request.icon());
        int id = categoryService.addCategory(category);
        return ApiResponse.created(toRow(categoryService.getCategoryById(id)), "Category added.");
    }

    @PutMapping("/{id}")
    public ResponseEntity<Map<String, Object>> update(@PathVariable int id,
                                                      @Valid @RequestBody CategoryRequest request)
            throws SQLException {
        categoryService.updateCategory(id, request.name(), request.type(), request.color(), request.icon());
        return ApiResponse.ok(toRow(categoryService.getCategoryById(id)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> delete(@PathVariable int id) throws SQLException {
        categoryService.deleteCategory(id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("deleted", id);
        return ApiResponse.ok(data);
    }

    /** Per-type totals for the composition bars on the Categories page. */
    @GetMapping("/summary")
    public ResponseEntity<Map<String, Object>> summary() throws SQLException {
        Map<String, List<Category>> grouped = categoryService.groupByType();
        Map<String, Object> data = new LinkedHashMap<>();
        for (Map.Entry<String, List<Category>> entry : grouped.entrySet()) {
            List<Map<String, Object>> rows = new ArrayList<>();
            java.math.BigDecimal total = java.math.BigDecimal.ZERO;
            for (Category category : entry.getValue()) {
                rows.add(toRow(category));
                total = total.add(category.getTotalAmount() == null ? java.math.BigDecimal.ZERO
                        : category.getTotalAmount());
            }
            Map<String, Object> block = new LinkedHashMap<>();
            block.put("categories", rows);
            block.put("total", total);
            block.put("count", rows.size());
            data.put(entry.getKey().toLowerCase(), block);
        }
        return ApiResponse.ok(data);
    }

    private Map<String, Object> toRow(Category category) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("categoryId", category.getCategoryId());
        row.put("name", category.getCategoryName());
        row.put("type", category.getCategoryType());
        row.put("color", category.getColor() == null ? "#7C5CFC" : category.getColor());
        row.put("icon", category.getIcon());
        row.put("totalAmount", category.getTotalAmount() == null ? java.math.BigDecimal.ZERO
                : category.getTotalAmount());
        row.put("totalFormatted", com.billbuddy.util.FormatUtils.currency(
                category.getTotalAmount() == null ? java.math.BigDecimal.ZERO : category.getTotalAmount()));
        row.put("transactionCount", category.getTransactionCount());
        return row;
    }
}
