package com.codegenesis.platform.version;

import org.openqa.selenium.*;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.interactions.Actions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.net.HttpCookie;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Optional, opt-in check of the actual production build against the embedded server. */
final class VersionBrowser {
    private final ChromeDriver chrome = new ChromeDriver(new ChromeOptions()
            .addArguments("--headless=new", "--lang=zh-CN", "--disable-background-networking"));
    private final WebDriverWait wait = new WebDriverWait(chrome, Duration.ofSeconds(12));
    private final Path output = Path.of("target", "visual-checks");

    private WebElement visible(String selector) {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector(selector)));
    }

    private void click(String selector) {
        wait.until(ExpectedConditions.elementToBeClickable(By.cssSelector(selector))).click();
    }

    private void openRestoreDialog() {
        click(".versions footer .ant-btn-primary");
        visible(".ant-modal-footer .ant-btn-primary");
        // The dialog scales in from the triggering button. Wait for the real hit area.
        wait.until(d -> (Boolean) chrome.executeScript("""
                const dialog = document.querySelector('.ant-modal');
                if (!dialog || dialog.getAnimations().some(a => a.playState === 'running')) return false;
                return [...dialog.querySelectorAll('.ant-modal-footer button')].every(button => {
                  const r = button.getBoundingClientRect();
                  return button.contains(document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2));
                });
                """));
    }

    private void width(int w, int h) {
        chrome.executeCdpCommand("Emulation.setDeviceMetricsOverride", Map.of(
                "width",w, "height",h, "deviceScaleFactor", w < 640 ? 2 : 1.5, "mobile",w<640));
    }

    private void capture(String name) throws Exception {
        wait.until(x -> (Boolean) chrome.executeScript("return document.fonts.status==='loaded'"));
        Files.write(output.resolve(name+".png"), chrome.getScreenshotAs(OutputType.BYTES));
    }

    private void captureChat(String name) throws Exception {
        new Actions(chrome).moveToElement(visible(".app-name")).perform();
        wait.until(x -> (Boolean) chrome.executeScript("""
                const icons = [...document.querySelectorAll('.avatar-ai img')];
                return icons.length > 0 && icons.every(img => img.complete && img.naturalWidth > 0);
                """));
        chrome.executeScript("const box=document.querySelector('.messages-container'); box.scrollTop=box.scrollHeight;");
        wait.until(ExpectedConditions.textToBePresentInElementLocated(
                By.cssSelector(".message-item:last-child .version-link"), "V5"));
        capture(name);
    }

    private void verifyFrame(String selector, String heading) {
        wait.until(ExpectedConditions.frameToBeAvailableAndSwitchToIt(By.cssSelector(selector)));
        try {
            assertEquals(heading, visible("h1").getText());
        } finally {
            chrome.switchTo().defaultContent();
        }
    }

    void verifyVue(String url) {
        try {
            chrome.get(url);
            assertEquals("second", visible("h1").getText());
        } finally {
            chrome.quit();
        }
    }

    private void assertFits() {
        assertEquals(Boolean.FALSE, chrome.executeScript("""
                const visible = x => x.clientWidth && x.getBoundingClientRect().width;
                return document.documentElement.scrollWidth > window.innerWidth + 1 ||
                    [...document.querySelectorAll('.composer-footer,.mode-options,.input-actions,.header-bar,.report,.report-grid,.metrics,.tabs,.versions footer,.step-line,.activity')]
                    .some(x => visible(x) && x.scrollWidth > x.clientWidth + 2);
                """));
    }

    private void openWorkspace(String apiRoot, List<HttpCookie> cookies) throws Exception {
        Files.createDirectories(output);
        chrome.get(apiRoot + "/health/");
        for (var cookie : cookies) {
            chrome.manage().addCookie(new Cookie.Builder(cookie.getName(), cookie.getValue()).path("/api").build());
        }
        chrome.get(apiRoot + "/");
    }

    void verifyStop(String apiRoot, List<HttpCookie> cookies) throws Exception {
        try {
            width(390, 844);
            openWorkspace(apiRoot, cookies);
            click("#mine .app-info");
            visible(".stop-active");
            assertFits();
            click(".stop-active");
            wait.until(ExpectedConditions.invisibilityOfElementLocated(By.cssSelector(".stop-active")));
            wait.until(ExpectedConditions.textToBePresentInElementLocated(
                    By.cssSelector(".message-item:last-child"), "未创建版本"));
            visible(".chat-textarea").sendKeys("继续修改");
            wait.until(ExpectedConditions.elementToBeClickable(By.cssSelector(".send-message")));
        } catch (Exception | AssertionError e) {
            capture("other-tab-failed");
            throw e;
        } finally {
            chrome.quit();
        }
    }

    void verifyAgents(String apiRoot, List<HttpCookie> cookies, Runnable finishRepair) throws Exception {
        try {
            width(1440, 940);
            openWorkspace(apiRoot, cookies);
            visible(".prompt-input").sendKeys("每日习惯追踪与每周进度表，展示今日清单和完成率。");
            assertTrue(visible(".mode-trigger").getText().contains("快速生成"));
            for (int w : new int[]{320,390,768,1024,1440}) {
                width(w, 940);
                assertFits();
            }
            click(".mode-trigger");
            visible(".mode-options [data-mode='TEAM']");
            click(".mode-options [data-mode='SMART']");
            assertTrue(visible(".mode-trigger").getText().contains("智能修复"));
            click(".mode-trigger");
            click(".mode-options [data-mode='TEAM']");
            assertTrue(visible(".mode-trigger").getText().contains("双 Agent"));
            wait.until(ExpectedConditions.invisibilityOfElementLocated(By.cssSelector(".mode-options")));
            new Actions(chrome).moveToElement(visible(".hero-container h1")).perform();
            capture("agent-home");
            width(390, 844);
            assertFits();
            capture("agent-home-mobile");
            width(1440, 940);
            click(".create-btn");
            wait.until(ExpectedConditions.textToBePresentInElementLocated(
                    By.cssSelector(".message-item:last-child .version-link"), "V1"));
            verifyFrame(".preview-iframe", "今天，也在稳步前进。");
            assertTrue(visible(".mode-trigger").getText().contains("双 Agent"));
            visible(".chat-textarea").sendKeys("给今日清单加一个「仅看待办」开关，再次点击可以显示全部。");
            click(".mode-trigger");
            visible(".mode-options [aria-checked='true']");
            wait.until(x -> (Boolean) chrome.executeScript("""
                    const el = document.querySelector('.ant-popover:not(.ant-popover-hidden)');
                    return el && el.getAnimations().every(a => a.playState !== 'running');
                    """));
            wait.until(ExpectedConditions.invisibilityOfElementLocated(By.cssSelector(".ant-message-notice")));
            capture("agent-modes");
            click(".mode-options [data-mode='TEAM']");
            click(".send-message");
            wait.until(ExpectedConditions.textToBePresentInElementLocated(By.cssSelector(".activity .feedback"), "筛选按钮"));
            assertTrue(visible(".activity").getText().contains("第 2 轮"));
            assertFalse(visible(".mode-trigger").isEnabled());
            assertFalse(visible("button[aria-label='历史版本']").isEnabled());
            assertTrue(visible("button[aria-label='历史版本']").getText().contains("V1"));
            assertTrue(visible(".preview-baseline").getText().contains("V1"));
            verifyFrame(".preview-iframe", "今天，也在稳步前进。");
            capture("agent-repair");
            finishRepair.run();
            wait.until(ExpectedConditions.textToBePresentInElementLocated(
                    By.cssSelector(".message-item:last-child .version-link"), "V2"));
            wait.until(ExpectedConditions.textToBePresentInElementLocated(By.cssSelector(".message-item:last-child .receipt"), "修复 1 次"));
            verifyFrame(".preview-iframe", "今天，也在稳步前进。");
            wait.until(ExpectedConditions.frameToBeAvailableAndSwitchToIt(By.cssSelector(".preview-iframe")));
            try {
                click("#filter");
                assertEquals(1, chrome.findElements(By.cssSelector("li")).stream().filter(WebElement::isDisplayed).count());
                click("#filter");
                assertEquals(4, chrome.findElements(By.cssSelector("li")).stream().filter(WebElement::isDisplayed).count());
            } finally {
                chrome.switchTo().defaultContent();
            }
            capture("agent-workspace");
            width(390, 844);
            visible(".messages-container");
            chrome.executeScript("const box=document.querySelector('.messages-container'); box.scrollTop=box.scrollHeight;");
            assertFits();
            capture("agent-workspace-mobile");
            width(1440, 940);
            click(".message-item:last-child .report-link");
            visible(".report .reviews article:nth-of-type(2)");
            assertEquals(1, chrome.findElements(By.cssSelector(".process .rejected")).size());
            assertEquals(8, chrome.findElements(By.cssSelector(".process li")).size());
            assertTrue(visible(".report h2").getText().contains("V2"));
            assertTrue(visible(".report .reviews").getText().contains("筛选与还原路径完整"));
            width(1440, 1000);
            assertFits();
            capture("agent-report");
            for (int w : new int[]{1100,1024,768,390,320}) {
                width(w, 844);
                visible(".report .reviews");
                assertFits();
                if (w == 390) capture("agent-report-mobile");
            }
            width(1440, 940);
            click(".report .changes button");
            visible(".source .line.ADD");
            click(".report-tab");
            click(".timeline button:nth-child(2)");
            wait.until(ExpectedConditions.textToBePresentInElementLocated(By.cssSelector(".report h2"), "V1"));
            assertEquals(1, chrome.findElements(By.cssSelector(".report .reviews article")).size());
            click(".timeline button:first-child");
            wait.until(ExpectedConditions.textToBePresentInElementLocated(By.cssSelector(".report h2"), "V2"));
            click(".versions footer button");
            width(390, 844);
            visible(".chat-textarea");
            click(".mode-trigger");
            visible(".mode-options [data-mode='TEAM']");
            assertFits();
            click(".mode-options [data-mode='TEAM']");
            visible(".chat-textarea").sendKeys("保留失败后的草稿");
            click(".send-message");
            visible(".activity.stopped");
            assertEquals("保留失败后的草稿", visible(".chat-textarea").getDomProperty("value"));
            assertFalse(visible(".messages-container").getText().contains("不可提交的输出"));
            assertFits();
            wait.until(ExpectedConditions.elementToBeClickable(By.cssSelector(".chat-textarea")))
                    .sendKeys(Keys.chord(Keys.CONTROL, "a"), Keys.BACK_SPACE, "这一轮停止后保留输入");
            click(".send-message");
            click(".stop-generation");
            wait.until(ExpectedConditions.textToBePresentInElementLocated(
                    By.cssSelector(".message-item:last-child .activity.stopped"), "已停止生成"));
            assertEquals("这一轮停止后保留输入", visible(".chat-textarea").getDomProperty("value"));
            assertFits();
            chrome.navigate().refresh();
            assertTrue(visible(".mode-trigger").getText().contains("双 Agent"));
            width(1440, 940);
            click("button[aria-label='历史版本']");
            wait.until(ExpectedConditions.numberOfElementsToBe(By.cssSelector(".timeline button"), 2));
        } catch (Exception | AssertionError e) {
            capture("agent-failed");
            throw e;
        } finally {
            finishRepair.run();
            chrome.quit();
        }
    }

    void verify(String apiRoot, List<HttpCookie> cookies, Runnable otherEditor, Path historicalFile) throws Exception {
        try {
            width(1440,920);
            openWorkspace(apiRoot, cookies);
            click("#mine .app-info");
            verifyFrame(".preview-iframe", "今天，也在稳步前进。");
            wait.until(ExpectedConditions.textToBePresentInElementLocated(
                    By.cssSelector("button[aria-label='历史版本']"), "V5"));
            String toggle = ".message-item:last-child .code-toggle";
            click(toggle);
            assertTrue(visible(".reply-code pre").getText().contains("Dayleaf"));
            click(toggle);
            wait.until(ExpectedConditions.invisibilityOfElementLocated(By.cssSelector(".reply-code")));
            captureChat("workspace");
            width(390,844);
            visible(".chat-textarea");
            captureChat("workspace-m");
            click(".workspace-switch button:last-child");
            verifyFrame(".preview-iframe","今天，也在稳步前进。");
            capture("preview-m");
            click(".workspace-switch button:first-child");
            width(1440,920);
            visible(".chat-textarea").sendKeys("保留此输入草稿");
            click("button[aria-label='历史版本']");
            click(".timeline button:nth-child(4)");
            verifyFrame(".from iframe","今天，也在稳步前进。");
            verifyFrame(".to iframe","今天的习惯");
            capture("versions");
            click(".versions header .tabs button[aria-label='代码差异']");
            visible(".source .line.DELETE");
            capture("version-diff");
            click(".versions header .tabs button:nth-child(2)");
            for (int w : new int[]{1024,768,390,320}) {
                width(w,844);
                if (w<640) {
                    visible(".switch button");
                    click(".switch button:first-child");
                    verifyFrame(".from iframe","今天，也在稳步前进。");
                    click(".switch button:last-child");
                    verifyFrame(".to iframe","今天的习惯");
                }
                assertEquals(Boolean.FALSE,chrome.executeScript("""
                    return document.documentElement.scrollWidth>window.innerWidth ||
                      [...document.querySelectorAll('.versions,.versions header,.versions footer,.header-bar,.versions .tabs')]
                         .some(x=>x.clientWidth && x.scrollWidth>x.clientWidth+2)
                    """),"width="+w);
                if (w==390) capture("versions-mobile");
            }
            openRestoreDialog();
            click(".ant-modal-footer button:first-child");
            wait.until(ExpectedConditions.invisibilityOfElementLocated(By.cssSelector(".ant-modal")));
            openRestoreDialog();
            click(".ant-modal-footer .ant-btn-primary");
            wait.until(ExpectedConditions.textToBePresentInElementLocated(By.cssSelector(".versions footer"), "V6"));
            assertTrue(visible(".versions footer").getText().contains("线上 V4"));
            click(".restored button");
            wait.until(ExpectedConditions.textToBePresentInElementLocated(By.cssSelector(".versions footer"), "V7"));
            click(".versions footer button");
            click(".workspace-switch button:first-child");
            assertEquals("保留此输入草稿",visible(".chat-textarea").getDomProperty("value"));
            width(1280,820);
            click(".input-actions .send-message");
            wait.until(ExpectedConditions.textToBePresentInElementLocated(
                    By.cssSelector("button[aria-label='历史版本']"), "V8"));
            verifyFrame(".preview-iframe", "继续编辑成功");
            click(".version-link");
            visible(".versions .frames");
            wait.until(ExpectedConditions.textToBePresentInElementLocated(By.cssSelector(".versions .frames header"), "V1"));
            verifyFrame(".to iframe", "今天的习惯");
            // Another browser commits while the restore confirmation is open.
            openRestoreDialog();
            otherEditor.run();
            click(".ant-modal-footer .ant-btn-primary");
            wait.until(ExpectedConditions.textToBePresentInElementLocated(By.cssSelector(".versions footer"), "工作 V9"));
            assertEquals("恢复到 V1", visible(".versions footer .ant-btn-primary").getText().strip());
            assertTrue(visible(".versions footer").getText().contains("线上 V4"));
            // A corrupt version shows an explicit error. A verified retry unlocks restore.
            var original = Files.readAllBytes(historicalFile);
            try {
                Files.writeString(historicalFile, "corrupt");
                click(".to header button");
                wait.until(ExpectedConditions.textToBePresentInElementLocated(By.cssSelector(".to .center"), "版本文件不完整"));
                assertFalse(visible(".versions footer .ant-btn-primary").isEnabled());
            } finally {
                Files.write(historicalFile, original);
            }
            click(".to .center button");
            verifyFrame(".to iframe", "今天的习惯");
            assertTrue(visible(".versions footer .ant-btn-primary").isEnabled());
        } catch (Exception | AssertionError e) {
            capture("failed");
            throw e;
        } finally {
            chrome.quit();
        }
    }
}
