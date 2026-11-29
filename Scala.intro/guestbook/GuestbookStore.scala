package guestbook

import java.time.Instant

final case class GuestbookEntry(id: Long, name: String, message: String, createdAt: Instant)
case object DatabaseFailure

trait GuestbookStore:
  def sign(name: String, message: String): Either[DatabaseFailure.type, GuestbookEntry]
  def latest(limit: Int): Either[DatabaseFailure.type, Seq[GuestbookEntry]]
  def find(id: Long): Either[DatabaseFailure.type, Option[GuestbookEntry]]

// Existing local exercises can run without a DB; never pretend entries were persisted.
object UnavailableGuestbookStore extends GuestbookStore:
  def sign(name: String, message: String) = Left(DatabaseFailure)
  def latest(limit: Int) = Left(DatabaseFailure)
  def find(id: Long) = Left(DatabaseFailure)
