import os
import sys
import time
import traceback
from datetime import datetime, timezone
from pathlib import Path

from selenium import webdriver
from selenium.webdriver.common.by import By
from selenium.webdriver.chrome.options import Options
from selenium.webdriver.support.ui import WebDriverWait
from selenium.webdriver.support import expected_conditions as EC

ARTIFACT_DIR = Path(os.environ.get("HYDRA_CI_ARTIFACT_DIR", "desktop-ci-artifacts"))
ARTIFACT_DIR.mkdir(parents=True, exist_ok=True)
LOG_FILE = ARTIFACT_DIR / "app.log"


def log(message: str) -> None:
    line = f"{datetime.now(timezone.utc).isoformat()} {message}"
    print(line, flush=True)
    with LOG_FILE.open("a", encoding="utf-8") as stream:
        stream.write(line + "\n")


def screenshot(driver, name: str) -> None:
    path = ARTIFACT_DIR / f"{name}.png"
    try:
        if driver.save_screenshot(str(path)):
            log(f"SCREENSHOT {path.name}")
        else:
            log(f"SCREENSHOT_FAIL {name} returned false")
    except Exception as error:
        log(f"SCREENSHOT_FAIL {name} {error}")


def wait_for(driver, condition, name: str, timeout: int = 300) -> None:
    log(f"WAIT_START {name} timeout={timeout}s")
    WebDriverWait(driver, timeout).until(condition)
    log(f"WAIT_PASS {name}")


def main() -> int:
    app_exe = os.environ.get("APP_EXE")
    if not app_exe:
        raise RuntimeError("APP_EXE is not set")
    if not Path(app_exe).exists():
        raise RuntimeError(f"Installed application was not found: {app_exe}")

    options = Options()
    options.set_capability("tauri:options", {"application": app_exe})
    driver = None
    try:
        log(f"TEST_START app={app_exe}")
        driver = webdriver.Remote(command_executor="http://127.0.0.1:4444", options=options)
        driver.set_window_size(1280, 860)
        screenshot(driver, "00-launch")

        wait_for(driver, lambda d: d.find_element(By.CSS_SELECTOR, ".connection-pill"), "app window")
        screenshot(driver, "01-chat-page")

        wait_for(
            driver,
            lambda d: "Model ready" in d.find_element(By.CSS_SELECTOR, ".connection-pill").text,
            "model download/load",
            timeout=600,
        )
        screenshot(driver, "02-model-ready")

        chat_input = WebDriverWait(driver, 30).until(
            EC.element_to_be_clickable((By.CSS_SELECTOR, '[data-testid="chat-input"]'))
        )
        chat_input.send_keys("hi")
        log("INPUT_ENTERED text=hi")
        screenshot(driver, "03-hi-entered")

        driver.find_element(By.CSS_SELECTOR, '[aria-label="Send message"]').click()
        log("SEND_MESSAGE text=hi")
        screenshot(driver, "04-response-started")

        def assistant_response(d):
            nodes = d.find_elements(By.CSS_SELECTOR, ".message-assistant .message-content p")
            return any(node.text.strip() for node in nodes)

        wait_for(driver, assistant_response, "assistant response", timeout=600)
        screenshot(driver, "05-response-complete")
        log("PASS assistant response received")
        return 0
    except Exception:
        log("FAIL " + traceback.format_exc())
        if driver is not None:
            screenshot(driver, "failure")
        return 1
    finally:
        if driver is not None:
            try:
                driver.quit()
            except Exception as error:
                log(f"DRIVER_CLOSE_FAIL {error}")
        log("TEST_END")


if __name__ == "__main__":
    sys.exit(main())
