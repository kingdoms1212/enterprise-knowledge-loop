// [S060] 2026-12-09 Core 통합 시험을 공통 기반과 영역별 단계로 분리
package com.ekl.core.it;

/** Base for step classes: each one groups the scenario steps of one business area. */
abstract class ScenarioSteps extends FlowSupport {
    ScenarioSteps(FlowSupport test) {
        copyFrom(test);
    }
}
