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
                "width",w, "height",h, "deviceScaleFactor",1,"mobile",w<640));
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

    void verify(String apiRoot, List<HttpCookie> cookies, Runnable otherEditor, Path historicalFile) throws Exception {
        try {
            Files.createDirectories(output);
            width(1440,920);
            chrome.get(apiRoot + "/health/");
            for (var cookie : cookies) {
                chrome.manage().addCookie(new Cookie.Builder(cookie.getName(), cookie.getValue()).path("/api").build());
            }
            chrome.get(apiRoot + "/");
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
            click(".versions header .tabs button:last-child");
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
            click(".input-actions button");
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
