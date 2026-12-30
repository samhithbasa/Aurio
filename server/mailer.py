"""All of Aurio's outgoing email. Uses Brevo (HTTPS) when a key is set, otherwise SMTP."""
import asyncio
import html
import os
import smtplib
from email.message import EmailMessage

import httpx


class MailError(Exception):
    pass


class MailNotSetUp(MailError):
    pass


def configured() -> bool:
    return bool(os.getenv("MAIL_FROM") and (os.getenv("BREVO_API_KEY") or os.getenv("SMTP_PASSWORD")))


def _page(title: str, body: str, code: str = "") -> str:
    box = (
        f'<p style="font-size:34px;letter-spacing:10px;font-weight:700;color:#3B4FE0;'
        f'background:#EEF1FF;border-radius:16px;padding:18px;text-align:center">{code}</p>'
        if code else ""
    )
    return (
        '<div style="font-family:Arial,sans-serif;max-width:440px;margin:auto;padding:28px;color:#1E2440">'
        f'<h2 style="margin:0 0 12px">{html.escape(title)}</h2>'
        f'<p style="line-height:1.55">{html.escape(body)}</p>{box}'
        '<p style="color:#7A809C;font-size:13px">Aurio</p></div>'
    )


def _smtp(to: str, subject: str, text: str, page: str) -> None:
    msg = EmailMessage()
    msg["Subject"], msg["From"], msg["To"] = subject, f"Aurio <{os.environ['MAIL_FROM']}>", to
    msg.set_content(text)
    msg.add_alternative(page, subtype="html")
    host, port = os.getenv("SMTP_HOST", "smtp.gmail.com"), int(os.getenv("SMTP_PORT", "465"))
    if port == 465:
        server = smtplib.SMTP_SSL(host, port, timeout=15)
    else:
        server = smtplib.SMTP(host, port, timeout=15)
        server.starttls()
    with server:
        server.login(os.getenv("SMTP_USER") or os.environ["MAIL_FROM"], os.environ["SMTP_PASSWORD"])
        server.send_message(msg)


async def send(to: str, subject: str, body: str, code: str = "") -> None:
    if not configured():
        raise MailNotSetUp("Email is not set up on the server")
    text = f"{body}\n\n{code}".strip()
    page = _page(subject, body, code)
    try:
        if key := os.getenv("BREVO_API_KEY"):
            async with httpx.AsyncClient(timeout=15) as http:
                reply = await http.post(
                    "https://api.brevo.com/v3/smtp/email",
                    headers={"api-key": key},
                    json={
                        "sender": {"name": "Aurio", "email": os.environ["MAIL_FROM"]},
                        "to": [{"email": to}],
                        "subject": subject,
                        "textContent": text,
                        "htmlContent": page,
                    },
                )
                reply.raise_for_status()
        else:
            await asyncio.to_thread(_smtp, to, subject, text, page)
    except (httpx.HTTPError, OSError, smtplib.SMTPException) as e:
        raise MailError(f"Email could not be sent ({type(e).__name__})") from e


async def send_code(to: str, code: str, purpose: str) -> None:
    if purpose == "reset":
        await send(to, "Reset your Aurio password",
                   "Use this code to choose a new password. It works for 10 minutes. "
                   "If you did not ask for it, you can ignore this email.", code)
    else:
        await send(to, "Your Aurio code",
                   "Use this code to finish creating your account. It works for 10 minutes.", code)


async def send_welcome(to: str, name: str) -> None:
    await send(to, "Welcome to Aurio", f"Hi {name}, your account is ready. Enjoy the music.")


async def send_password_changed(to: str) -> None:
    await send(to, "Your Aurio password was changed",
               "Your password was just changed and every phone was signed out. "
               "If this was not you, reset your password in the app now.")
