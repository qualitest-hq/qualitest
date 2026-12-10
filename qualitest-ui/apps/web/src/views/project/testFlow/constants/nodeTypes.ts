/**
 * 节点库与画布卡片的类型元数据：主题色、图标、说明、新建默认 data。
 * 节点 type 字符串集合由共享的 KNOWN_NODE_TYPES 提供，本文件只补展示与 defaults。
 * 新建节点时 createNodeData 读取 NODE_TYPES[type].defaults；卡片标题读 label。
 *
 * 每种节点只有一种主色（NODE_COLORS），顶栏/徽章等继承 CSS 变量 --node-accent。
 * flow / env / asset 作用域色只用在属性面板编辑区，不画进节点卡片。
 */
import { DELAY_DEFAULT_MS } from '@/utils/flow/delayConstants';
import { DEFAULT_FROM, DEFAULT_MAX_STEPS } from '@/utils/flow/flowContractDefaults';
import { defaultHttpFallbackOut } from '@/utils/flow/httpEntryDefaults';
import { defaultInputFields } from '@/utils/flow/inputFields';
import {
  KNOWN_NODE_TYPES,
  NODE_TYPE_LABELS,
  type KnownNodeType,
} from '@/utils/flow/nodeTypes';
import { nextSnowflakeId } from '@/utils/flow/snowflakeId';
import { defaultSubflowFallbackOut } from '@/utils/flow/subflowEntryDefaults';

import { SCRIPT_DEFAULT_TIMEOUT_MS } from './flowConfig';

/** 画布节点 type 字符串，取值来自已知节点类型表 */
export type FlowNodeTypeKey = KnownNodeType;

/** 展示名统一取自 NODE_TYPE_LABELS，避免与共享表漂移 */
const L = NODE_TYPE_LABELS;

/** 各节点类型的主题色（画布单色来源） */
export const NODE_COLORS = {
  http: '#0b6edc',
  'http-external': '#0369a1',
  assert: '#16a34a',
  delay: '#64748b',
  condition: '#c2410c',
  assign: '#9333ea',
  script: '#0891b2',
  subflow: '#6366f1',
  input: '#d97706',
  'scenario-entry': '#0f766e',
  'http-entry': '#0369a1',
  'subflow-entry': '#4f46e5',
  'http-return': '#0e7490',
  'subflow-return': '#4338ca',
  pluginAction: '#334155',
} as const;

/** 单个节点类型的展示与默认值配置 */
export interface NodeTypeConfig {
  /** 节点库与画布显示的名称 */
  label: string;
  /** 主题色 */
  color: string;
  /** 节点图标缩写文字 */
  icon: string;
  /** 节点库中的一句话说明 */
  desc: string;
  /** 新建该类型节点时写入 data 的初始值 */
  defaults: Record<string, unknown>;
  /**
   * 是否进入节点库「内置可添加」目录；默认 true。
   * false：仅作引擎落点 / 画布卡片元数据（如 pluginAction，由插件调色板步骤添加）。
   */
  inPalette?: boolean;
}

/**
 * 各 type 的展示元数据与新建默认 data；key 须覆盖全部已知节点类型。
 * 三种入口默认字段不同：
 * - scenario-entry：inSeedKeys（键提示）+ scenarios（含 inSeed 测值）
 * - http-entry：完整 fallbackOut（status/headers/body）
 * - subflow-entry：inputDecl + 业务对象 fallbackOut
 * 返回节点默认 from=flow.out；http-return 另带 status=200。
 */
export const NODE_TYPES = {
  'scenario-entry': {
    label: L['scenario-entry'],
    color: NODE_COLORS['scenario-entry'],
    icon: 'SC',
    desc: '人跑 / 套件 · inSeedKeys 提示 + 场景 inSeed',
    defaults: {
      doc: '',
      maxSteps: DEFAULT_MAX_STEPS,
      /** 可选：提示各场景 inSeed 宜填的键 */
      inSeedKeys: [],
      scenarios: [],
    },
  },
  'http-entry': {
    label: L['http-entry'],
    color: NODE_COLORS['http-entry'],
    icon: 'HE',
    desc: '开放入站 · method/path/fallbackOut',
    defaults: {
      method: 'POST',
      /** 空 path：避免连拖多个入口时默认撞车；半成品可存，配好 path 后再开放 */
      path: '',
      envId: '',
      doc: '',
      maxSteps: DEFAULT_MAX_STEPS,
      /** 整次未碰到返回节点时对外写出的完整 HTTP 包 */
      fallbackOut: defaultHttpFallbackOut(),
    },
  },
  'subflow-entry': {
    label: L['subflow-entry'],
    color: NODE_COLORS['subflow-entry'],
    icon: 'SE',
    desc: '被父流调用 · inputDecl / 业务 fallbackOut',
    defaults: {
      doc: '',
      maxSteps: DEFAULT_MAX_STEPS,
      /** 父流 inputs 应对齐的扁平键清单 */
      inputDecl: [],
      /** 业务兜底对象；引擎收束时包成 out.body 再挂父 */
      fallbackOut: defaultSubflowFallbackOut(),
    },
  },
  'http-return': {
    label: L['http-return'],
    color: NODE_COLORS['http-return'],
    icon: 'HR',
    desc: '定稿 out 并立刻写出',
    defaults: {
      from: DEFAULT_FROM,
      status: 200,
    },
  },
  'subflow-return': {
    label: L['subflow-return'],
    color: NODE_COLORS['subflow-return'],
    icon: 'SR',
    desc: '定稿 out 并挂父节点',
    defaults: {
      from: DEFAULT_FROM,
    },
  },
  http: {
    label: L.http,
    color: NODE_COLORS.http,
    icon: 'HTTP',
    desc: '调用项目接口 · 含响应提取',
    defaults: {
      testProjectApiId: '',
      timeoutMs: 30000,
      extracts: [],
    },
  },
  'http-external': {
    label: L['http-external'],
    color: NODE_COLORS['http-external'],
    icon: '↗HTTP',
    desc: '调用任意 URL · OAuth / 第三方回调',
    defaults: {
      url: '',
      method: 'GET',
      requestValue: {
        headers: {},
        cookies: {},
        query: {},
        body: '',
      },
      preRequestScript: '',
      postRequestScript: '',
      successCheck: { bizCode: { mode: 'off' } },
      timeoutMs: 30000,
      extracts: [],
      extractsOnFailure: 'skip',
    },
  },
  assert: {
    label: L.assert,
    color: NODE_COLORS.assert,
    icon: 'AST',
    desc: '断言校验',
    defaults: {
      rules: [{ left: 'http.body.data.code', operator: 'eq', right: '0' }],
    },
  },
  delay: {
    label: L.delay,
    color: NODE_COLORS.delay,
    icon: 'DLY',
    desc: '等待毫秒',
    defaults: {
      ms: DELAY_DEFAULT_MS,
    },
  },
  condition: {
    label: L.condition,
    color: NODE_COLORS.condition,
    icon: 'IF',
    desc: 'IF / ELIF / ELSE 分支',
    defaults: {
      branches: null,
    },
  },
  assign: {
    label: L.assign,
    color: NODE_COLORS.assign,
    icon: 'ASN',
    desc: '写入流程变量 flow 或出参 out · = += -= *= /=',
    defaults: {
      assignments: [{ scope: 'flow', name: 'pollAttempt', op: 'set', value: '0' }],
    },
  },
  script: {
    label: L.script,
    color: NODE_COLORS.script,
    icon: 'SCR',
    desc: '受限脚本 · flow 变量拼装 / JSON / 签名',
    defaults: {
      language: 'javascript',
      source: "ctx.setFlow('demo', ctx.jsonStringify({ ok: true }));",
      timeoutMs: SCRIPT_DEFAULT_TIMEOUT_MS,
    },
  },
  subflow: {
    label: L.subflow,
    color: NODE_COLORS.subflow,
    icon: 'SUB',
    desc: '引用子流 · 登录 / OAuth 等复用块',
    defaults: {
      subflowId: '',
      inputs: [],
    },
  },
  input: {
    label: L.input,
    color: NODE_COLORS.input,
    icon: 'IN',
    desc: '暂停等待人工输入 · 写入 flow',
    defaults: {
      // 暂停等人填表时的默认提示文案（给人看）
      hintText: '请填写后继续',
      fields: defaultInputFields(),
    },
  },
  // 引擎落点：不进节点库内置目录；可添加项只来自已启用插件 ui.palette.nodes
  pluginAction: {
    label: L.pluginAction,
    color: NODE_COLORS.pluginAction,
    icon: 'PA',
    desc: '调用已启用插件能力 · 由插件调色板步骤添加',
    inPalette: false,
    defaults: {
      pluginId: '',
      paletteNodeId: '',
      capability: '',
      config: {},
    },
  },
} as const satisfies Record<FlowNodeTypeKey, NodeTypeConfig>;

/** 编译期校验：NODE_TYPES 必须覆盖全部已知节点类型 key */
void (KNOWN_NODE_TYPES satisfies readonly FlowNodeTypeKey[]);

/** assign 节点快捷预设：轮询计数与标志位 */
export const ASSIGN_PRESETS = [
  { id: 'set0', label: '计数清零', assignment: { scope: 'flow', name: 'pollAttempt', op: 'set', value: '0' } },
  { id: 'add1', label: '计数 +1', assignment: { scope: 'flow', name: 'pollAttempt', op: 'add', step: 1, ifMissing: 0 } },
  { id: 'flag', label: '标记 true', assignment: { scope: 'flow', name: 'ready', op: 'set', value: 'true' } },
];

export const ASSERT_PRESETS = [
  { id: 'code0', label: 'Body code = 0', rule: { left: 'http.body.data.code', operator: 'eq', right: '0' } },
  { id: 'duration', label: '耗时 < 3s', rule: { left: 'http.duration', operator: 'lt', right: '3000' } },
];

export const ASSERT_LEFT_LABELS: Record<string, string> = {
  'http.duration': '耗时(ms)',
};

/** condition 节点默认分支：一条 IF + 一条 ELSE（分支 id 为雪花数字串） */
export function defaultConditionBranches() {
  return [
    { id: nextSnowflakeId(), kind: 'if', conditions: [{ left: 'flow.code', operator: 'eq', right: '0' }] },
    { id: nextSnowflakeId(), kind: 'else', conditions: [] },
  ];
}