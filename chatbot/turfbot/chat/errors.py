"""Friendly messages for Anthropic API failures (shown in the chat, the technical detail goes to the log)."""
from __future__ import annotations

import anthropic


def describe(exc: Exception, model: str) -> str:
    if isinstance(exc, anthropic.AuthenticationError):
        return "The Anthropic API key was rejected. Check ANTHROPIC_API_KEY in the chatbot's .env file."
    if isinstance(exc, anthropic.PermissionDeniedError):
        return "This Anthropic API key is not allowed to use that model or feature."
    if isinstance(exc, anthropic.NotFoundError):
        return f"The model '{model}' is not available to this API key. Set ANTHROPIC_MODEL in .env to a model you can use."
    if isinstance(exc, anthropic.RateLimitError):
        return "Claude's rate limit was reached. Please wait a minute and ask again."
    if isinstance(exc, anthropic.APIStatusError) and (exc.status_code == 529 or "overloaded" in str(exc).lower()):
        return "Claude is overloaded right now. Please try again in a few moments."
    if isinstance(exc, anthropic.BadRequestError):
        return f"The Anthropic API rejected the request: {getattr(exc, 'message', str(exc))[:300]}"
    if isinstance(exc, anthropic.InternalServerError):
        return "The Anthropic API had an internal error. Please try again."
    if isinstance(exc, anthropic.APITimeoutError):
        return "Claude took too long to answer. Please try again, or ask a narrower question."
    if isinstance(exc, anthropic.APIConnectionError):
        return "The Anthropic API cannot be reached from the chatbot server (network or proxy problem)."
    name = exc.__class__.__name__
    if name == "GraphRecursionError":
        return "This question needed too many lookups. Please ask a narrower question."
    return f"TurfBot hit an unexpected error ({name}). The details are in its log."
