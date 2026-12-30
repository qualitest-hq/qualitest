package com.qualitest.web.controller.project;

import com.qualitest.common.annotation.Log;
import com.qualitest.common.core.controller.BaseController;
import com.qualitest.common.core.domain.R;
import com.qualitest.common.core.domain.entity.SysUser;
import com.qualitest.common.core.page.TableDataInfo;
import com.qualitest.common.core.text.Convert;
import com.qualitest.common.enums.BusinessType;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.common.utils.SecurityUtils;
import com.qualitest.common.utils.poi.ExcelUtil;
import com.qualitest.project.domain.TestProjectMember;
import com.qualitest.project.enums.TestProjectMemberPerm;
import com.qualitest.project.enums.TestProjectMemberRole;
import com.qualitest.project.params.TestProjectMemberParams;
import com.qualitest.project.result.TestProjectMemberResult;
import com.qualitest.project.service.ITestProjectMemberService;
import com.qualitest.system.service.ISysUserService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 测试项目成员接口。
 * 列表、导出须带项目 id，并要求该项目的 member:view。
 * 按成员行 id 访问时先查库所属项目再判定权限。
 * 新增、候选用户要求 member:add；修改按成员行所属项目要求 member:edit。
 * 批量删除在方法内按涉及项目校验 member:remove。
 * 把成员升为所有者时，还要在方法内校验 project:transfer。
 * 非所有者操作所有者、操作其他管理员、管理员指定所有者，仍按角色层级拒绝。
 *
 * @author qualitest
 * @date 2026-02-05
 */
@RestController
@RequestMapping("/project/testProjectMember")
@AllArgsConstructor
public class TestProjectMemberController extends BaseController {

    /** 项目成员业务 */
    private final ITestProjectMemberService testProjectMemberService;

    /** 系统用户查询 */
    private final ISysUserService userService;

    /**
     * 查询测试项目成员列表。须带项目 id，并具备该项目的 member:view。项目 id 为空时判定失败。
     *
     * @param params 查询条件
     * @return 分页列表
     */
    @PreAuthorize("@ss.hasPermi('project:testProjectMember:list') and @ps.hasPermi(#params.testProjectId, 'member:view')")
    @GetMapping("/list")
    public TableDataInfo list(@Valid TestProjectMemberParams params) {
        startPage();
        List<TestProjectMemberResult> list = testProjectMemberService.selectTestProjectMemberResultList(params);
        return getDataTable(list);
    }

    /**
     * 导出测试项目成员列表。须带项目 id，并具备该项目的 member:view。
     *
     * @param response 响应流
     * @param params 查询条件
     */
    @PreAuthorize("@ss.hasPermi('project:testProjectMember:export') and @ps.hasPermi(#params.testProjectId, 'member:view')")
    @Log(title = "测试项目成员", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, @Valid TestProjectMemberParams params) {
        List<TestProjectMemberResult> list = testProjectMemberService.selectTestProjectMemberResultList(params);
        ExcelUtil<TestProjectMemberResult> util = new ExcelUtil<>(TestProjectMemberResult.class);
        util.exportExcel(response, list, "测试项目成员数据");
    }

    /**
     * 获取测试项目成员详细信息。按成员行 id 查库所属项目，再要求该项目的 member:view。
     *
     * @param testProjectMemberId 成员主键
     * @return 成员详情
     */
    @PreAuthorize("@ss.hasPermi('project:testProjectMember:query') and @ps.hasMemberPermi(#testProjectMemberId, 'member:view')")
    @GetMapping(value = "/{testProjectMemberId}")
    public R<TestProjectMemberResult> getInfo(@PathVariable("testProjectMemberId") Long testProjectMemberId) {
        return ok(testProjectMemberService.selectTestProjectMemberResult(testProjectMemberId));
    }

    /**
     * 分页查询可加入项目的用户。须具备该项目的 member:add。项目 id 为空时判定失败。
     *
     * @param user          查询条件
     * @param testProjectId 测试项目ID
     * @param retainUserId  可选；保留在候选列表中的用户 id
     * @return 分页用户列表
     */
    @PreAuthorize("@ss.hasPermi('project:testProjectMember:add') and @ps.hasPermi(#testProjectId, 'member:add')")
    @GetMapping("/selectableUsers")
    public TableDataInfo selectableUsers(
            SysUser user,
            @RequestParam("testProjectId") Long testProjectId,
            @RequestParam(value = "retainUserId", required = false) Long retainUserId
    ) {
        List<Long> exclude = testProjectMemberService.listMemberUserIdsByTestProjectId(testProjectId);
        if (retainUserId != null) {
            exclude.remove(retainUserId);
        }
        user.setExcludeUserIds(exclude);
        startPage();
        List<SysUser> list = userService.selectUserList(user);
        return getDataTable(list);
    }

    /**
     * 新增测试项目成员。须具备请求体项目的 member:add。项目 id 为空时判定失败。
     * 新指定为所有者时还需具备 project:transfer；非所有者不能操作所有者或其他管理员，项目管理员不能指定为所有者。
     *
     * @param testProjectMember 成员信息
     * @return 操作结果
     */
    @PreAuthorize("@ss.hasPermi('project:testProjectMember:add') and @ps.hasPermi(#testProjectMember.testProjectId, 'member:add')")
    @Log(title = "测试项目成员", businessType = BusinessType.INSERT)
    @PostMapping
    @Transactional(rollbackFor = Exception.class)
    public R<Void> add(@RequestBody TestProjectMember testProjectMember) {
        Long testProjectId = testProjectMember.getTestProjectId();
        String loginMemberRole = testProjectMemberService.getCheckProjectMemberRole(testProjectId);
        requireTransferIfAssigningOwner(testProjectId, null, testProjectMember.getMemberRole());
        assertNonOwnerMayManageTarget(loginMemberRole, null, testProjectMember.getMemberRole());
        return toR(testProjectMemberService.insertTestProjectMember(testProjectMember));
    }

    /**
     * 修改测试项目成员。按成员行 id 查库所属项目，再要求该项目的 member:edit。
     * 升为所有者时还需具备 project:transfer；非所有者不能操作所有者、不能操作其他管理员、项目管理员不能指定为所有者。
     * 写库前把项目 id 和用户 id 钉回库中值，禁止改挂项目或改绑用户。
     *
     * @param testProjectMember 成员信息
     * @return 操作结果
     */
    @PreAuthorize("@ss.hasPermi('project:testProjectMember:edit') and @ps.hasMemberPermi(#testProjectMember.testProjectMemberId, 'member:edit')")
    @Log(title = "测试项目成员", businessType = BusinessType.UPDATE)
    @PutMapping
    @Transactional(rollbackFor = Exception.class)
    public R<Void> edit(@RequestBody TestProjectMember testProjectMember) {
        TestProjectMember existing = testProjectMemberService.selectTestProjectMemberById(testProjectMember.getTestProjectMemberId());
        if (existing == null) {
            throw new ServiceException("成员不存在");
        }
        String loginMemberRole = testProjectMemberService.getCheckProjectMemberRole(existing.getTestProjectId());
        testProjectMember.setTestProjectId(existing.getTestProjectId());
        testProjectMember.setUserId(existing.getUserId());
        String newRole = testProjectMember.getMemberRole();
        if (newRole == null || newRole.isEmpty()) {
            newRole = existing.getMemberRole();
        }
        requireTransferIfAssigningOwner(existing.getTestProjectId(), existing.getMemberRole(), newRole);
        assertNonOwnerMayManageTarget(loginMemberRole, existing, newRole);
        return toR(testProjectMemberService.updateTestProjectMember(testProjectMember));
    }

    /**
     * 删除测试项目成员。批量 id 在方法内按每个涉及项目校验 member:remove。
     * 非所有者不能删除所有者或其他管理员。
     *
     * @param testProjectMemberIds 成员主键数组
     * @return 操作结果
     */
    @PreAuthorize("@ss.hasPermi('project:testProjectMember:remove')")
    @Log(title = "测试项目成员", businessType = BusinessType.DELETE)
    @DeleteMapping("/{testProjectMemberIds}")
    @Transactional(rollbackFor = Exception.class)
    public R<Void> remove(@PathVariable Long[] testProjectMemberIds) {
        List<Long> idList = Convert.toLongList(testProjectMemberIds);
        Set<Long> managedProjectIds = new HashSet<>();
        for (Long id : idList) {
            TestProjectMember member = testProjectMemberService.selectTestProjectMemberById(id);
            if (member == null) {
                continue;
            }
            Long testProjectId = member.getTestProjectId();
            String loginMemberRole = testProjectMemberService.getCheckProjectMemberRole(testProjectId);
            if (managedProjectIds.add(testProjectId)) {
                testProjectMemberService.requirePerm(testProjectId, TestProjectMemberPerm.MEMBER_REMOVE);
            }
            // 校验操作者与目标成员的层级约束
            assertNonOwnerMayManageTarget(loginMemberRole, member, member.getMemberRole());
        }
        return toR(testProjectMemberService.logicDeleteTestProjectMemberByIdList(idList));
    }

    /**
     * 新升为所有者时须具备 project:transfer。原本已是所有者则不再要求。
     *
     * @param testProjectId 项目ID
     * @param oldRole       原角色；新增时为 null
     * @param newRole       目标角色
     */
    private void requireTransferIfAssigningOwner(Long testProjectId, String oldRole, String newRole) {
        if (!TestProjectMemberRole.isOwner(newRole)) {
            return;
        }
        if (TestProjectMemberRole.isOwner(oldRole)) {
            return;
        }
        testProjectMemberService.requirePerm(testProjectId, TestProjectMemberPerm.PROJECT_TRANSFER);
    }

    /**
     * 非所有者/系统管理员：不能操作所有者、不能操作其他管理员；项目管理员不能指定为所有者。
     *
     * @param loginMemberRole 当前登录者在项目中的角色
     * @param target          目标成员；新增时为 null
     * @param newRole         目标角色（新增指定或修改后的角色）
     */
    private void assertNonOwnerMayManageTarget(
            String loginMemberRole,
            TestProjectMember target,
            String newRole
    ) {
        if (TestProjectMemberRole.isOwner(loginMemberRole)
                || TestProjectMemberRole.isSysAdmin(loginMemberRole)) {
            return;
        }
        if (target != null && TestProjectMemberRole.isOwner(target.getMemberRole())) {
            throw new ServiceException("不能操作所有者");
        }
        if (target != null
                && TestProjectMemberRole.isAdmin(target.getMemberRole())
                && !Objects.equals(target.getUserId(), SecurityUtils.getUserId())) {
            throw new ServiceException("不能操作其他管理员");
        }
        if (TestProjectMemberRole.isAdmin(loginMemberRole)
                && TestProjectMemberRole.isOwner(newRole)) {
            throw new ServiceException("项目管理员不能指定成员为所有者");
        }
    }
}
