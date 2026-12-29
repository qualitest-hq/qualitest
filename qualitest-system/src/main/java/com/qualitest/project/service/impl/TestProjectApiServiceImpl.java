package com.qualitest.project.service.impl;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.util.ApiTestValuePeelSupport;
import com.qualitest.flow.http.RequestValueSupport;
import com.qualitest.project.auth.ApiAuthConfigSupport;
import com.qualitest.project.auth.ManagedAuthHeaderSupport;
import com.qualitest.common.utils.DateUtils;
import com.qualitest.flow.diagnose.ApiFlowHealthPersistService;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.domain.TestProjectApiGroup;
import com.qualitest.project.mapper.TestProjectApiGroupMapper;
import com.qualitest.project.mapper.TestProjectApiMapper;
import com.qualitest.project.params.TestProjectApiParams;
import com.qualitest.project.result.TestProjectApiResult;
import com.qualitest.project.service.ITestProjectApiService;
import com.qualitest.project.service.ITestProjectService;
import com.qualitest.project.support.ApiGroupPathSupport;
import com.qualitest.project.support.TestProjectApiEffectiveConfigResolver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Date;

/**
 * 测试项目APIService业务层处理
 *
 * @author qualitest
 * @date 2026-02-05
 */
@Service
public class TestProjectApiServiceImpl implements ITestProjectApiService {

    /** 单次批量 INSERT 的最大条数，防止 SQL 过长 */
    private static final int INSERT_BATCH_SIZE = 100;

    @Autowired
    private TestProjectApiMapper testProjectApiMapper;

    @Autowired
    private ITestProjectService testProjectService;

    /** 删除/变更 API 后，回写引用流的 api_health_* 字段 */
    @Autowired
    private ApiFlowHealthPersistService apiFlowHealthPersistService;

    @Autowired
    private TestProjectApiGroupMapper testProjectApiGroupMapper;

    /**
     * 查询测试项目API列表
     *
     * @param testProjectApi 测试项目API
     * @return 测试项目API
     */
    @Override
    public List<TestProjectApi> selectTestProjectApiList(TestProjectApi testProjectApi) {
        return testProjectApiMapper.selectTestProjectApiList(testProjectApi);
    }

    /**
     * 查询测试项目API
     *
     * @param testProjectApiId 测试项目API主键
     * @return 测试项目API
     */
    @Override
    public TestProjectApi selectTestProjectApiById(Long testProjectApiId) {
        return testProjectApiMapper.selectTestProjectApiById(testProjectApiId);
    }

    /**
     * 查询测试项目APIResult列表。
     * 返回前按分组表回写各行 apiGroup 点号路径。
     *
     * @param params 测试项目APIParams
     * @return 测试项目APIResult集合
     */
    @Override
    public List<TestProjectApiResult> selectTestProjectApiResultList(TestProjectApiParams params) {
        List<TestProjectApiResult> list = testProjectApiMapper.selectTestProjectApiResultList(params);
        fillApiGroupFromTree(list, params.getTestProjectId());
        return list;
    }

    /**
     * 获取 API 详情；返回前将 request_value 叠加到 request/response，供调试/设计页直接展示有效配置。
     * 同时按分组表回写 apiGroup 点号路径。
     */
    @Override
    public TestProjectApiResult selectTestProjectApiResult(Long testProjectApiId) {
        TestProjectApiResult result = testProjectApiMapper.selectTestProjectApiResult(testProjectApiId);
        result = applyEffectiveConfigForRead(result);
        fillManagedAuthHeader(result);
        if (result != null) {
            fillApiGroupFromTree(List.of(result), result.getTestProjectId());
        }
        return result;
    }

    /**
     * 单条新增测试项目 API，写入后刷新所属项目的 api_count。
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public int insertTestProjectApi(TestProjectApi testProjectApi) {
        if (Objects.isNull(testProjectApi.getTestProjectApiId())) {
            testProjectApi.setTestProjectApiId(IdUtil.getSnowflakeNextId());
        }
        peelStructureTestValues(testProjectApi, null);
        normalizeRequestValueAuth(testProjectApi);
        testProjectApi.setCreateTime(DateUtils.getNowDate());
        int rows = testProjectApiMapper.insertTestProjectApi(testProjectApi);
        refreshProjectApiCount(testProjectApi.getTestProjectId());
        return rows;
    }

    /**
     * 批量新增测试项目 API，按 INSERT_BATCH_SIZE 拆成多段执行。
     * 不刷新 api_count，由导入流程在全部落库后统一调用 refreshApiCount。
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public int batchInsertTestProjectApi(List<TestProjectApi> testProjectApiList) {
        if (testProjectApiList == null || testProjectApiList.isEmpty()) {
            return 0;
        }
        Date now = DateUtils.getNowDate();
        for (TestProjectApi api : testProjectApiList) {
            if (Objects.isNull(api.getTestProjectApiId())) {
                api.setTestProjectApiId(IdUtil.getSnowflakeNextId());
            }
            if (api.getCreateTime() == null) {
                api.setCreateTime(now);
            }
            peelStructureTestValues(api, null);
            normalizeRequestValueAuth(api);
        }
        int total = 0;
        for (int i = 0; i < testProjectApiList.size(); i += INSERT_BATCH_SIZE) {
            int end = Math.min(i + INSERT_BATCH_SIZE, testProjectApiList.size());
            total += testProjectApiMapper.batchInsertTestProjectApi(testProjectApiList.subList(i, end));
        }
        return total;
    }

    /**
     * 修改测试项目API
     *
     * @param testProjectApi 测试项目API
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public int updateTestProjectApi(TestProjectApi testProjectApi) {
        TestProjectApi existing = null;
        if (testProjectApi.getTestProjectApiId() != null
                && (testProjectApi.getRequestConfig() != null || testProjectApi.getResponseConfig() != null)
                && testProjectApi.getRequestValue() == null
                && testProjectApi.getResponseValue() == null) {
            existing = testProjectApiMapper.selectTestProjectApiById(testProjectApi.getTestProjectApiId());
        }
        peelStructureTestValues(testProjectApi, existing);
        normalizeRequestValueAuth(testProjectApi);
        testProjectApi.setUpdateTime(DateUtils.getNowDate());
        return testProjectApiMapper.updateTestProjectApi(testProjectApi);
    }

    /**
     * 保存前：若本次带了 request 或 response，把参数行上的值和示例拆进 request_value / response_value。
     */
    private void peelStructureTestValues(TestProjectApi api, TestProjectApi existing) {
        if (api == null) {
            return;
        }
        boolean peelReq = api.getRequestConfig() != null;
        boolean peelResp = api.getResponseConfig() != null;
        if (!peelReq && !peelResp) {
            return;
        }
        String baseRv = api.getRequestValue() != null ? api.getRequestValue()
                : (existing != null ? existing.getRequestValue() : null);
        String baseRespV = api.getResponseValue() != null ? api.getResponseValue()
                : (existing != null ? existing.getResponseValue() : null);
        ApiTestValuePeelSupport.PeelResult peeled = ApiTestValuePeelSupport.peel(
                peelReq ? api.getRequestConfig() : "{}",
                peelResp ? api.getResponseConfig() : "{}",
                baseRv,
                baseRespV);
        if (peelReq) {
            api.setRequestConfig(peeled.getRequestConfig());
            api.setRequestValue(peeled.getRequestValue());
        }
        if (peelResp) {
            api.setResponseConfig(peeled.getResponseConfig());
            api.setResponseValue(peeled.getResponseValue());
        }
    }

    /**
     * 本次写入带了 {@code requestValue.auth} 时，用 {@link ApiAuthConfigSupport#toStorageJson}
     * 校验并规范化（none 落成干净 {@code {"mode":"none"}}）；非法 mode 抛业务异常。
     */
    static void normalizeRequestValueAuth(TestProjectApi api) {
        if (api == null || StrUtil.isBlank(api.getRequestValue())) {
            return;
        }
        JSONObject rv;
        try {
            rv = JSONObject.parseObject(api.getRequestValue());
        } catch (Exception e) {
            return;
        }
        if (rv == null || !rv.containsKey(RequestValueSupport.KEY_AUTH)) {
            return;
        }
        Object authRaw = rv.get(RequestValueSupport.KEY_AUTH);
        if (authRaw == null) {
            return;
        }
        String authJson = authRaw instanceof String
                ? (String) authRaw
                : JSONUtil.toJsonStr(authRaw);
        String normalized = ApiAuthConfigSupport.normalizeToJson(authJson);
        rv.put(RequestValueSupport.KEY_AUTH, JSONObject.parseObject(normalized));
        api.setRequestValue(rv.toJSONString());
    }

    /**
     * 批量删除测试项目API
     *
     * @param testProjectApiIdList 需要删除的测试项目API主键集合
     * @return 结果
     */
    @Override
    public int deleteTestProjectApiByIdList(List<Long> testProjectApiIdList) {
        return testProjectApiMapper.deleteTestProjectApiByIdList(testProjectApiIdList);
    }

    /**
     * 删除测试项目API信息
     *
     * @param testProjectApiId 测试项目API主键
     * @return 结果
     */
    @Override
    public int deleteTestProjectApiById(Long testProjectApiId) {
        return testProjectApiMapper.deleteTestProjectApiById(testProjectApiId);
    }

    /**
     * 逻辑删除测试项目API信息
     *
     * @param testProjectApiId 测试项目API主键
     * @return 结果
     */
    /**
     * 逻辑删除单个测试项目 API。
     * 内部走批量删除逻辑：删前按项目归组，删后刷新项目 api_count，并对引用流回写 api_health_*。
     */
    @Override
    public int logicDeleteTestProjectApiById(Long testProjectApiId) {
        return logicDeleteTestProjectApiByIdList(
                testProjectApiId == null ? List.of() : List.of(testProjectApiId));
    }

    /**
     * 批量逻辑删除测试项目 API。
     * <p>
     * 删除前按所属项目归组 API id；删除成功后：
     * 刷新各项目的 api_count；对仍绑定这些 API id 的测试流重新体检并回写 api_health_*
     * （常见结果为 API_MISSING）。
     *
     * @param testProjectApiIdList 待删除的 API id 列表
     * @return 影响行数
     */
    @Override
    public int logicDeleteTestProjectApiByIdList(List<Long> testProjectApiIdList) {
        Map<Long, List<Long>> apisByProject = groupApiIdsByProject(testProjectApiIdList);
        List<Long> projectIds = testProjectApiMapper.selectDistinctTestProjectIdsByApiIdList(testProjectApiIdList);
        int rows = testProjectApiMapper.logicDeleteTestProjectApiByIdList(testProjectApiIdList);
        if (rows > 0) {
            projectIds.forEach(this::refreshProjectApiCount);
            for (Map.Entry<Long, List<Long>> entry : apisByProject.entrySet()) {
                apiFlowHealthPersistService.refreshByApiIds(entry.getKey(), entry.getValue());
            }
        }
        return rows;
    }

    /**
     * 删除前查询每条 API 所属项目，得到「项目 id → API id 列表」映射，
     * 供删除后按项目回写引用流的健康字段。
     */
    private Map<Long, List<Long>> groupApiIdsByProject(List<Long> testProjectApiIdList) {
        Map<Long, List<Long>> apisByProject = new HashMap<>();
        if (testProjectApiIdList == null || testProjectApiIdList.isEmpty()) {
            return apisByProject;
        }
        for (Long apiId : testProjectApiIdList) {
            if (apiId == null) {
                continue;
            }
            TestProjectApi api = testProjectApiMapper.selectTestProjectApiById(apiId);
            if (api != null && api.getTestProjectId() != null) {
                apisByProject.computeIfAbsent(api.getTestProjectId(), k -> new ArrayList<>()).add(apiId);
            }
        }
        return apisByProject;
    }

    /**
     * 查询测试项目API数量
     *
     * @param params 测试项目APIParams
     * @return 数量
     */
    @Override
    public int selectTestProjectApiCount(TestProjectApiParams params) {
        return testProjectApiMapper.selectTestProjectApiCount(params);
    }

    /**
     * 按条件查询单条测试项目API
     *
     * @param params 测试项目APIParams
     * @return 测试项目API
     */
    @Override
    public TestProjectApi selectTestProjectApiOne(TestProjectApiParams params) {
        return testProjectApiMapper.selectTestProjectApiOne(params);
    }

    /**
     * 按 test_project_api 实际未删除条数，回写 test_project.api_count。
     */
    private void refreshProjectApiCount(Long testProjectId) {
        if (testProjectId != null) {
            testProjectService.refreshApiCount(testProjectId);
        }
    }

    /**
     * 读详情后置：把测试值层中的默认值、示例叠到 Result 的 requestConfig / responseConfig，再返回前端。
     */
    private TestProjectApiResult applyEffectiveConfigForRead(TestProjectApiResult result) {
        TestProjectApiEffectiveConfigResolver.overlayResultConfigs(result);
        return result;
    }

    /**
     * 接口详情读路径附上托管鉴权头，供调试台展示。
     * 是否展示由 {@link ManagedAuthHeaderSupport} 裁决（none / 缺失 / 非法 → null）。
     */
    private void fillManagedAuthHeader(TestProjectApiResult result) {
        if (result == null) {
            return;
        }
        String authJson = authJsonFromRequestValue(result);
        if (StrUtil.isBlank(authJson)) {
            result.setManagedAuthHeader(null);
            return;
        }
        String projectAuthJson = null;
        if (result.getTestProjectId() != null) {
            var project = testProjectService.selectTestProjectById(result.getTestProjectId());
            if (project != null) {
                projectAuthJson = project.getAuthProfiles();
            }
        }
        result.setManagedAuthHeader(ManagedAuthHeaderSupport.resolve(
                authJson, projectAuthJson, result.getApiPath()));
    }

    /**
     * 详情/列表展示分组名以分组表为准；无 apiGroupId 时保留行上文字列。
     * 同一项目只查一次分组树。
     */
    private void fillApiGroupFromTree(List<TestProjectApiResult> rows, Long testProjectId) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        Map<Long, Map<Long, TestProjectApiGroup>> groupsByProject = new HashMap<>();
        for (TestProjectApiResult result : rows) {
            if (result.getApiGroupId() == null) {
                continue;
            }
            Long projectId = testProjectId != null ? testProjectId : result.getTestProjectId();
            if (projectId == null) {
                continue;
            }
            Map<Long, TestProjectApiGroup> byId = groupsByProject.computeIfAbsent(projectId, this::loadGroupIndex);
            String path = ApiGroupPathSupport.dottedPath(byId, result.getApiGroupId());
            if (path != null) {
                result.setApiGroup(path);
            }
        }
    }

    /** 加载项目未删除分组，并建成 id 到分组的索引，供拼点号路径。 */
    private Map<Long, TestProjectApiGroup> loadGroupIndex(Long testProjectId) {
        List<TestProjectApiGroup> groups = testProjectApiGroupMapper.selectTestProjectApiGroupList(
                TestProjectApiGroup.builder().testProjectId(testProjectId).delStatus(0).build());
        return ApiGroupPathSupport.indexById(groups);
    }

    /**
     * 从 requestValue 取出 auth 桶 JSON；无桶则 null。是否展示托管行由 ManagedAuthHeaderSupport 决定。
     */

    static String authJsonFromRequestValue(TestProjectApiResult result) {
        if (result == null) {
            return null;
        }
        var rv = RequestValueSupport.fromApiRequestValue(
                TestProjectApi.builder()
                        .requestValue(result.getRequestValue())
                        .requestConfig(result.getRequestConfig())
                        .build());
        var auth = rv.getJSONObject(RequestValueSupport.KEY_AUTH);
        if (auth == null || auth.isEmpty()) {
            return null;
        }
        return auth.toJSONString();
    }
}

