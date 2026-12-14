package com.codegenesis.platform.utils;

import cn.hutool.core.io.FileUtil;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.File;

@Slf4j
class WebScreenshotUtilsTest {

    @Test
    void saveWebPageScreenshot() {
        String testUrl = "data:text/html,<h1>CodeGenesis</h1>";
        String webPageScreenshot = WebScreenshotUtils.saveWebPageScreenshot(testUrl);
        Assertions.assertNotNull(webPageScreenshot);
        File screenshotFile = new File(webPageScreenshot);
        Assertions.assertTrue(screenshotFile.exists() && screenshotFile.length() > 0);
        // 清理测试生成的临时截图目录
        FileUtil.del(screenshotFile.getParentFile());
    }
}
